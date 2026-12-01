package com.digitalbank.exception;

import org.springframework.http.HttpStatus;

public class IdempotencyKeyConflictException extends BusinessException {

    public IdempotencyKeyConflictException(String idempotencyKey) {
        super(HttpStatus.CONFLICT, "Idempotency key already used",
                "Idempotency key '%s' was already used for a different transfer.".formatted(idempotencyKey));
    }
}
