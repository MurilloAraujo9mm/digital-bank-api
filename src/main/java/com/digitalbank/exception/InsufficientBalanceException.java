package com.digitalbank.exception;

import java.util.UUID;

import org.springframework.http.HttpStatus;

public class InsufficientBalanceException extends BusinessException {

    public InsufficientBalanceException(UUID accountId) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "Insufficient balance",
                "Account %s does not have enough balance for this operation.".formatted(accountId));
    }
}
