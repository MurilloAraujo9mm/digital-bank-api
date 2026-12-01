package com.digitalbank.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.digitalbank.entity.Transfer;
import io.swagger.v3.oas.annotations.media.Schema;

public record TransferResponse(
        @Schema(example = "0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10")
        UUID id,

        @Schema(example = "11111111-1111-1111-1111-111111111111")
        UUID sourceAccountId,

        @Schema(example = "22222222-2222-2222-2222-222222222222")
        UUID targetAccountId,

        @Schema(description = "Amount in BRL", example = "150.00")
        BigDecimal amount,

        @Schema(example = "2026-01-15T13:45:00Z")
        Instant createdAt) {

    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(transfer.getId(), transfer.getSourceAccountId(), transfer.getTargetAccountId(),
                transfer.getAmount(), transfer.getCreatedAt());
    }
}
