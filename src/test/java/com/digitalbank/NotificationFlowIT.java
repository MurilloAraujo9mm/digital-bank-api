package com.digitalbank;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.digitalbank.dto.AccountResponse;
import com.digitalbank.dto.Notification;
import com.digitalbank.dto.TransferResponse;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import tools.jackson.core.exc.StreamReadException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

class NotificationFlowIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ConsumerFactory<String, String> consumerFactory;

    @Value("${app.kafka.topics.transfer-completed}")
    private String topic;

    @Test
    void notifiesPayerAndPayeeOnceTheTransferIsPublished() {
        AccountResponse ana = openAccount("Ana Notify", "500.00");
        AccountResponse bruno = openAccount("Bruno Notify", "0.00");

        TransferResponse transfer = postTransfer(UUID.randomUUID().toString(), ana.id(), bruno.id(), "150.00")
                .expectStatus().isCreated()
                .expectBody(TransferResponse.class)
                .returnResult()
                .getResponseBody();

        await().atMost(Duration.ofSeconds(10)).until(() -> isPublished(transfer.id()));
        verify(notificationClient, timeout(10_000)).send(
                new Notification(ana.id(), "Ana Notify", "Você enviou R$ 150,00 para Bruno Notify"));
        verify(notificationClient, timeout(10_000)).send(
                new Notification(bruno.id(), "Bruno Notify", "Você recebeu R$ 150,00 de Ana Notify"));
    }

    @Test
    void sendsUnreadableEventsToTheDeadLetterTopic() {
        String key = UUID.randomUUID().toString();
        String deadLetterTopic = topic + "-dlt";

        kafkaTemplate.send(topic, key, "{not json");

        try (Consumer<String, String> consumer = consumerFactory.createConsumer("dead-letter-check", null)) {
            consumer.subscribe(List.of(deadLetterTopic));
            ConsumerRecord<String, String> deadLetter =
                    KafkaTestUtils.getSingleRecord(consumer, deadLetterTopic, Duration.ofSeconds(30));

            assertThat(deadLetter.key()).isEqualTo(key);
            assertThat(deadLetter.value()).isEqualTo("{not json");
            assertThat(deadLetter.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN).value())
                    .asString(StandardCharsets.UTF_8)
                    .isEqualTo(StreamReadException.class.getName());
        }
    }

    private boolean isPublished(UUID transferId) {
        return jdbcClient.sql("select published_at is not null from outbox_events where aggregate_id = ?")
                .param(transferId)
                .query(Boolean.class)
                .single();
    }
}
