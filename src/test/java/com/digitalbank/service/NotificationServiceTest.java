package com.digitalbank.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.digitalbank.client.NotificationClient;
import com.digitalbank.dto.Notification;
import com.digitalbank.messaging.TransferCompletedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BRUNO = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Mock
    private NotificationClient notificationClient;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void notifiesPayerAndPayee() {
        notificationService.notifyTransferCompleted(transferCompleted("150.00"));

        assertThat(sentNotifications()).containsExactly(
                new Notification(ANA, "Ana Souza", "Você enviou R$ 150,00 para Bruno Lima"),
                new Notification(BRUNO, "Bruno Lima", "Você recebeu R$ 150,00 de Ana Souza"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            0.50       | R$ 0,50
            1500.00    | R$ 1.500,00
            1234567.89 | R$ 1.234.567,89
            """)
    void formatsAmountAsBrazilianReal(String amount, String formatted) {
        notificationService.notifyTransferCompleted(transferCompleted(amount));

        assertThat(sentNotifications()).extracting(Notification::message)
                .containsExactly("Você enviou %s para Bruno Lima".formatted(formatted),
                        "Você recebeu %s de Ana Souza".formatted(formatted));
    }

    private static TransferCompletedEvent transferCompleted(String amount) {
        return new TransferCompletedEvent(UUID.randomUUID(), ANA, "Ana Souza", BRUNO, "Bruno Lima",
                new BigDecimal(amount), Instant.parse("2026-01-15T13:45:00Z"));
    }

    private List<Notification> sentNotifications() {
        ArgumentCaptor<Notification> notifications = ArgumentCaptor.forClass(Notification.class);
        verify(notificationClient, times(2)).send(notifications.capture());
        return notifications.getAllValues();
    }
}
