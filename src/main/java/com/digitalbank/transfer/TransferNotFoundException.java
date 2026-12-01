package com.digitalbank.transfer;

import java.util.UUID;

import com.digitalbank.shared.BusinessException;
import org.springframework.http.HttpStatus;

public class TransferNotFoundException extends BusinessException {

    public TransferNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Transfer not found", "Transfer %s not found.".formatted(id));
    }
}
