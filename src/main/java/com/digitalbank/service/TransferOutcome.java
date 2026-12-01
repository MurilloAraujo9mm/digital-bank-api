package com.digitalbank.service;

import com.digitalbank.dto.TransferResponse;

public sealed interface TransferOutcome {

    TransferResponse transfer();

    record Created(TransferResponse transfer) implements TransferOutcome {
    }

    record Replayed(TransferResponse transfer) implements TransferOutcome {
    }
}
