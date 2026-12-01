package com.digitalbank.messaging;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferCompletedEvent(
        UUID transferId,
        UUID sourceAccountId,
        String sourceAccountName,
        UUID targetAccountId,
        String targetAccountName,
        BigDecimal amount,
        Instant occurredAt) {
}
