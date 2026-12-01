package com.digitalbank.client;

import com.digitalbank.dto.Notification;

public interface NotificationClient {

    void send(Notification notification);
}
