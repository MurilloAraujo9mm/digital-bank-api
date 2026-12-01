package com.digitalbank.account;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
        @Schema(description = "Account holder's name", example = "Fernanda Alves")
        @NotBlank @Size(max = 120)
        String name,

        @Schema(description = "Opening balance in BRL, up to two decimal places", example = "250.00")
        @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2)
        BigDecimal initialBalance) {
}
