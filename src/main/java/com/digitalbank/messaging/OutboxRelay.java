package com.digitalbank.messaging;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.digitalbank.config.OutboxProperties;
import com.digitalbank.entity.OutboxEvent;
import com.digitalbank.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final OutboxProperties properties;
    private final String topic;

    public OutboxRelay(OutboxEventRepository outboxEventRepository, KafkaTemplate<String, String> kafkaTemplate,
            OutboxProperties properties, @Value("${app.kafka.topics.transfer-completed}") String topic) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${app.outbox.relay-interval}")
    @Transactional
    public void publishPendingEvents() {
        Map<OutboxEvent, CompletableFuture<?>> sends = new LinkedHashMap<>();
        for (OutboxEvent event : outboxEventRepository.findUnpublishedForUpdate(properties.batchSize())) {
            CompletableFuture<?> send = send(event);
            sends.put(event, send);
            if (send.isCompletedExceptionally()) {
                break;
            }
        }
        long deadline = System.nanoTime() + properties.sendTimeout().toNanos();
        sends.forEach((event, send) -> {
            if (acknowledged(event, send, deadline)) {
                event.markPublished();
            }
        });
    }

    private CompletableFuture<?> send(OutboxEvent event) {
        try {
            return kafkaTemplate.send(topic, event.getAggregateId().toString(), event.getPayload());
        } catch (RuntimeException ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }

    private boolean acknowledged(OutboxEvent event, CompletableFuture<?> send, long deadline) {
        try {
            send.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException ex) {
            log.warn("Could not publish outbox event {}, retrying on the next run", event.getId(), ex);
            return false;
        }
    }
}
