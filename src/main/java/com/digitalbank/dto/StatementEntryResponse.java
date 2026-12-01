package com.digitalbank.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.digitalbank.entity.Movement;
import com.digitalbank.entity.MovementType;
import io.swagger.v3.oas.annotations.media.Schema;

public record StatementEntryResponse(
        @Schema(example = "7d2e4c1a-9b3f-4a6e-8c5d-1f0e2a3b4c5d")
        UUID id,

        @Schema(description = "Transfer that produced this movement", example = "0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10")
        UUID transferId,

        @Schema(description = "DEBIT when money left the account, CREDIT when it came in", example = "DEBIT")
        MovementType type,

        @Schema(description = "Amount in BRL", example = "150.00")
        BigDecimal amount,

        @Schema(description = "Account balance right after this movement", example = "850.00")
        BigDecimal balanceAfter,

        @Schema(description = "The other account of the transfer", example = "22222222-2222-2222-2222-222222222222")
        UUID counterpartyAccountId,

        @Schema(example = "2026-01-15T13:45:00Z")
        Instant createdAt) {

    public static StatementEntryResponse from(Movement movement) {
        return new StatementEntryResponse(movement.getId(), movement.getTransferId(), movement.getType(),
                movement.getAmount(), movement.getBalanceAfter(), movement.getCounterpartyAccountId(),
                movement.getCreatedAt());
    }
}
