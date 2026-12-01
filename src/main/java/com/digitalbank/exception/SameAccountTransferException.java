package com.digitalbank.exception;

import java.util.UUID;

import org.springframework.http.HttpStatus;

public class SameAccountTransferException extends BusinessException {

    public SameAccountTransferException(UUID accountId) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "Same source and target account",
                "Account %s cannot transfer to itself.".formatted(accountId));
    }
}
