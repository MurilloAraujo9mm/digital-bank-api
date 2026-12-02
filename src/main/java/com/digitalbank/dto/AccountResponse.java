package com.digitalbank.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.digitalbank.entity.Account;
import io.swagger.v3.oas.annotations.media.Schema;

public record AccountResponse(
        @Schema(example = "11111111-1111-1111-1111-111111111111")
        UUID id,

        @Schema(example = "Ana Souza")
        String name,

        @Schema(description = "Current balance in BRL", example = "1000.00")
        BigDecimal balance,

        @Schema(example = "2026-01-15T13:45:00Z")
        Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getName(), account.getBalance(), account.getCreatedAt());
    }
}
