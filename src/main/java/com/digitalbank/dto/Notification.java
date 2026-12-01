package com.digitalbank.dto;

import java.util.UUID;

public record Notification(UUID accountId, String recipientName, String message) {
}
