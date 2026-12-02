package com.digitalbank.service;

import java.text.NumberFormat;
import java.util.Locale;

import com.digitalbank.client.NotificationClient;
import com.digitalbank.dto.Notification;
import com.digitalbank.messaging.TransferCompletedEvent;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {

    private static final Locale BRAZIL = Locale.of("pt", "BR");

    private final NotificationClient notificationClient;

    public NotificationService(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    public void notifyTransferCompleted(TransferCompletedEvent event) {
        String amount = NumberFormat.getCurrencyInstance(BRAZIL).format(event.amount());
        notificationClient.send(new Notification(event.sourceAccountId(), event.sourceAccountName(),
                "Você enviou %s para %s".formatted(amount, event.targetAccountName())));
        notificationClient.send(new Notification(event.targetAccountId(), event.targetAccountName(),
                "Você recebeu %s de %s".formatted(amount, event.sourceAccountName())));
    }
}
