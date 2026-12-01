package com.digitalbank.transfer;

import java.util.UUID;

import com.digitalbank.shared.BusinessException;
import org.springframework.http.HttpStatus;

public class SameAccountTransferException extends BusinessException {

    public SameAccountTransferException(UUID accountId) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "Same source and target account",
                "Account %s cannot transfer to itself.".formatted(accountId));
    }
}
