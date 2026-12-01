package com.digitalbank.account;

import java.util.UUID;

import com.digitalbank.shared.BusinessException;
import org.springframework.http.HttpStatus;

public class InsufficientBalanceException extends BusinessException {

    public InsufficientBalanceException(UUID accountId) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "Insufficient balance",
                "Account %s does not have enough balance for this operation.".formatted(accountId));
    }
}
