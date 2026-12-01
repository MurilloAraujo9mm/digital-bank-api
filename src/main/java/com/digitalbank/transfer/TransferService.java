package com.digitalbank.transfer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.digitalbank.account.Account;
import com.digitalbank.account.AccountNotFoundException;
import com.digitalbank.account.AccountRepository;
import com.digitalbank.statement.Movement;
import com.digitalbank.statement.MovementRepository;
import com.digitalbank.transfer.TransferOutcome.Created;
import com.digitalbank.transfer.TransferOutcome.Replayed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final MovementRepository movementRepository;

    public TransferService(AccountRepository accountRepository, TransferRepository transferRepository,
            MovementRepository movementRepository) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.movementRepository = movementRepository;
    }

    @Transactional
    public TransferOutcome transfer(String idempotencyKey, TransferRequest request) {
        UUID sourceId = request.sourceAccountId();
        UUID targetId = request.targetAccountId();
        if (sourceId.equals(targetId)) {
            throw new SameAccountTransferException(sourceId);
        }
        Map<UUID, Account> accounts = lockAccounts(sourceId, targetId);

        // Checked only after locking: a concurrent retry with the same key waits for the first request
        // to commit and then finds its transfer here, so the money never moves twice.
        Optional<Transfer> previous = transferRepository.findByIdempotencyKey(idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), request);
        }

        Account source = accounts.get(sourceId);
        Account target = accounts.get(targetId);
        source.debit(request.amount());
        target.credit(request.amount());
        Transfer transfer = insert(new Transfer(idempotencyKey, sourceId, targetId, request.amount()));
        movementRepository.saveAll(List.of(
                Movement.debit(source, target, transfer.getId(), transfer.getAmount()),
                Movement.credit(target, source, transfer.getId(), transfer.getAmount())));

        log.info("Transferred {} from account {} to account {} (transfer {})",
                transfer.getAmount(), sourceId, targetId, transfer.getId());
        return new Created(TransferResponse.from(transfer));
    }

    @Transactional(readOnly = true)
    public TransferResponse findById(UUID id) {
        return transferRepository.findById(id)
                .map(TransferResponse::from)
                .orElseThrow(() -> new TransferNotFoundException(id));
    }

    private Map<UUID, Account> lockAccounts(UUID sourceId, UUID targetId) {
        Map<UUID, Account> accounts = new HashMap<>();
        // Every transfer locks its accounts in ascending id order, so two transfers between the same
        // accounts, in either direction, queue on the same row instead of deadlocking.
        for (UUID id : Stream.of(sourceId, targetId).sorted().toList()) {
            accounts.put(id, accountRepository.findByIdForUpdate(id).orElseThrow(() -> new AccountNotFoundException(id)));
        }
        return accounts;
    }

    private TransferOutcome replay(Transfer transfer, TransferRequest request) {
        if (!transfer.matches(request.sourceAccountId(), request.targetAccountId(), request.amount())) {
            throw new IdempotencyKeyConflictException(transfer.getIdempotencyKey());
        }
        log.info("Replayed transfer {} for a repeated idempotency key", transfer.getId());
        return new Replayed(TransferResponse.from(transfer));
    }

    private Transfer insert(Transfer transfer) {
        try {
            return transferRepository.saveAndFlush(transfer);
        } catch (DataIntegrityViolationException ex) {
            // Requests reusing a key for other accounts do not wait on the same locks, so they can both
            // miss the lookup above; the unique index on the key then rejects all but the first.
            throw new IdempotencyKeyConflictException(transfer.getIdempotencyKey());
        }
    }
}
