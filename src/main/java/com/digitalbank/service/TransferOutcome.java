package com.digitalbank.service;

import com.digitalbank.dto.TransferResponse;

/**
 * Result of a transfer request: either the money moved now, or the idempotency key had already
 * been used for the same transfer and the original one is returned without moving money again.
 */
public sealed interface TransferOutcome {

    TransferResponse transfer();

    record Created(TransferResponse transfer) implements TransferOutcome {
    }

    record Replayed(TransferResponse transfer) implements TransferOutcome {
    }
}
