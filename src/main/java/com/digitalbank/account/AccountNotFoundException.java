package com.digitalbank.account;

import java.util.UUID;

import com.digitalbank.shared.BusinessException;
import org.springframework.http.HttpStatus;

public class AccountNotFoundException extends BusinessException {

    public AccountNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Account not found", "Account %s not found.".formatted(id));
    }
}
