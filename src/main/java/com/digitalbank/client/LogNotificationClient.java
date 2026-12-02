package com.digitalbank.client;

import com.digitalbank.dto.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LogNotificationClient implements NotificationClient {

    private static final Logger log = LoggerFactory.getLogger(LogNotificationClient.class);

    @Override
    public void send(Notification notification) {
        log.info("Notification sent to {} (account {}): {}",
                notification.recipientName(), notification.accountId(), notification.message());
    }
}
