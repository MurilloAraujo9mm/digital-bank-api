package com.digitalbank.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.digitalbank.dto.TransferRequest;
import com.digitalbank.dto.TransferResponse;
import com.digitalbank.entity.Account;
import com.digitalbank.entity.Movement;
import com.digitalbank.entity.OutboxEvent;
import com.digitalbank.entity.Transfer;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.exception.IdempotencyKeyConflictException;
import com.digitalbank.exception.SameAccountTransferException;
import com.digitalbank.exception.TransferNotFoundException;
import com.digitalbank.messaging.TransferCompletedEvent;
import com.digitalbank.repository.AccountRepository;
import com.digitalbank.repository.MovementRepository;
import com.digitalbank.repository.OutboxEventRepository;
import com.digitalbank.repository.TransferRepository;
import com.digitalbank.service.TransferOutcome.Created;
import com.digitalbank.service.TransferOutcome.Replayed;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);
    private static final String IDEMPOTENCY_KEY_CONSTRAINT = "uk_transfers_idempotency_key";

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final MovementRepository movementRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;

    public TransferService(AccountRepository accountRepository, TransferRepository transferRepository,
            MovementRepository movementRepository, OutboxEventRepository outboxEventRepository, JsonMapper jsonMapper) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.movementRepository = movementRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional
    public TransferOutcome transfer(String idempotencyKey, TransferRequest request) {
        UUID sourceId = request.sourceAccountId();
        UUID targetId = request.targetAccountId();
        if (sourceId.equals(targetId)) {
            throw new SameAccountTransferException(sourceId);
        }
        Map<UUID, Account> accounts = lockAccounts(sourceId, targetId);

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
        outboxEventRepository.save(transferCompleted(transfer, source, target));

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
        // fixed lock order avoids deadlocks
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

    private OutboxEvent transferCompleted(Transfer transfer, Account source, Account target) {
        TransferCompletedEvent event = new TransferCompletedEvent(transfer.getId(), source.getId(), source.getName(),
                target.getId(), target.getName(), transfer.getAmount(), transfer.getCreatedAt());
        return new OutboxEvent("Transfer", transfer.getId(), "TransferCompleted", jsonMapper.writeValueAsString(event));
    }

    private Transfer insert(Transfer transfer) {
        try {
            return transferRepository.saveAndFlush(transfer);
        } catch (DataIntegrityViolationException ex) {
            if (violatesIdempotencyKey(ex)) {
                throw new IdempotencyKeyConflictException(transfer.getIdempotencyKey());
            }
            throw ex;
        }
    }

    private static boolean violatesIdempotencyKey(DataIntegrityViolationException ex) {
        return ex.getCause() instanceof ConstraintViolationException violation
                && IDEMPOTENCY_KEY_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
    }
}
