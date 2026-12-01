package com.digitalbank.messaging;

import com.digitalbank.service.NotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TransferCompletedListener {

    private final JsonMapper jsonMapper;
    private final NotificationService notificationService;

    public TransferCompletedListener(JsonMapper jsonMapper, NotificationService notificationService) {
        this.jsonMapper = jsonMapper;
        this.notificationService = notificationService;
    }

    @KafkaListener(topics = "${app.kafka.topics.transfer-completed}", groupId = "notification-service")
    public void onTransferCompleted(String payload) {
        notificationService.notifyTransferCompleted(jsonMapper.readValue(payload, TransferCompletedEvent.class));
    }
}
