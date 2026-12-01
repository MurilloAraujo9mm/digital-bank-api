package com.digitalbank.messaging;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.digitalbank.config.OutboxProperties;
import com.digitalbank.entity.OutboxEvent;
import com.digitalbank.repository.OutboxEventRepository;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    private static final String TOPIC = "transfers.completed";
    private static final int BATCH_SIZE = 10;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        OutboxProperties properties = new OutboxProperties(BATCH_SIZE, Duration.ofMillis(100));
        relay = new OutboxRelay(outboxEventRepository, kafkaTemplate, properties, TOPIC);
    }

    @Test
    void publishesPendingEventsInOrderKeyedByAggregateAndMarksThemPublished() {
        OutboxEvent first = pendingEvent();
        OutboxEvent second = pendingEvent();
        when(outboxEventRepository.findUnpublishedForUpdate(BATCH_SIZE)).thenReturn(List.of(first, second));
        when(kafkaTemplate.send(eq(TOPIC), anyString(), anyString())).thenReturn(completedFuture(null));

        relay.publishPendingEvents();

        InOrder inOrder = inOrder(kafkaTemplate);
        inOrder.verify(kafkaTemplate).send(TOPIC, keyOf(first), first.getPayload());
        inOrder.verify(kafkaTemplate).send(TOPIC, keyOf(second), second.getPayload());
        assertThat(List.of(first, second)).extracting(OutboxEvent::getPublishedAt).doesNotContainNull();
    }

    @Test
    void stopsSendingWhenTheProducerRejectsAnEvent() {
        OutboxEvent published = pendingEvent();
        OutboxEvent rejected = pendingEvent();
        OutboxEvent next = pendingEvent();
        when(outboxEventRepository.findUnpublishedForUpdate(BATCH_SIZE)).thenReturn(List.of(published, rejected, next));
        when(kafkaTemplate.send(TOPIC, keyOf(published), published.getPayload())).thenReturn(completedFuture(null));
        when(kafkaTemplate.send(TOPIC, keyOf(rejected), rejected.getPayload()))
                .thenThrow(new KafkaException("Send failed", new TimeoutException("Topic not present in metadata")));

        relay.publishPendingEvents();

        assertThat(published.getPublishedAt()).isNotNull();
        assertThat(rejected.getPublishedAt()).isNull();
        assertThat(next.getPublishedAt()).isNull();
        verify(kafkaTemplate, never()).send(TOPIC, keyOf(next), next.getPayload());
    }

    @Test
    void sendsTheWholeBatchWithoutWaitingForEachAcknowledgement() {
        OutboxEvent unacknowledged = pendingEvent();
        OutboxEvent acknowledged = pendingEvent();
        when(outboxEventRepository.findUnpublishedForUpdate(BATCH_SIZE)).thenReturn(List.of(unacknowledged, acknowledged));
        when(kafkaTemplate.send(TOPIC, keyOf(unacknowledged), unacknowledged.getPayload()))
                .thenReturn(new CompletableFuture<>());
        when(kafkaTemplate.send(TOPIC, keyOf(acknowledged), acknowledged.getPayload())).thenReturn(completedFuture(null));

        relay.publishPendingEvents();

        assertThat(unacknowledged.getPublishedAt()).isNull();
        assertThat(acknowledged.getPublishedAt()).isNotNull();
    }

    private static OutboxEvent pendingEvent() {
        return new OutboxEvent("Transfer", UUID.randomUUID(), "TransferCompleted", "{\"amount\": 10.00}");
    }

    private static String keyOf(OutboxEvent event) {
        return event.getAggregateId().toString();
    }
}
