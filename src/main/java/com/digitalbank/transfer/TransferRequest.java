package com.digitalbank.transfer;

import java.math.BigDecimal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record TransferRequest(
        @Schema(description = "Account the money leaves", example = "11111111-1111-1111-1111-111111111111")
        @NotNull
        UUID sourceAccountId,

        @Schema(description = "Account the money goes to", example = "22222222-2222-2222-2222-222222222222")
        @NotNull
        UUID targetAccountId,

        @Schema(description = "Amount in BRL, up to two decimal places", example = "150.00")
        @NotNull @Positive @Digits(integer = 17, fraction = 2)
        BigDecimal amount) {
}
