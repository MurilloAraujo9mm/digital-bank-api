package com.digitalbank.messaging;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.digitalbank.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TransferCompletedListenerTest {

    @Mock
    private NotificationService notificationService;

    private TransferCompletedListener listener;

    @BeforeEach
    void setUp() {
        listener = new TransferCompletedListener(JsonMapper.builder().build(), notificationService);
    }

    @Test
    void notifiesTheTransferReadFromThePayload() {
        listener.onTransferCompleted("""
                {
                  "transferId": "0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10",
                  "sourceAccountId": "11111111-1111-1111-1111-111111111111",
                  "sourceAccountName": "Ana Souza",
                  "targetAccountId": "22222222-2222-2222-2222-222222222222",
                  "targetAccountName": "Bruno Lima",
                  "amount": 150.00,
                  "occurredAt": "2026-01-15T13:45:00Z"
                }
                """);

        verify(notificationService).notifyTransferCompleted(new TransferCompletedEvent(
                UUID.fromString("0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10"),
                UUID.fromString("11111111-1111-1111-1111-111111111111"), "Ana Souza",
                UUID.fromString("22222222-2222-2222-2222-222222222222"), "Bruno Lima",
                new BigDecimal("150.00"), Instant.parse("2026-01-15T13:45:00Z")));
    }

    @Test
    void rejectsUnreadablePayloadWithoutNotifying() {
        assertThatThrownBy(() -> listener.onTransferCompleted("{not json"))
                .isInstanceOf(JacksonException.class);

        verifyNoInteractions(notificationService);
    }
}
