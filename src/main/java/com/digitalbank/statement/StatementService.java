package com.digitalbank.statement;

import java.util.UUID;

import com.digitalbank.account.AccountNotFoundException;
import com.digitalbank.account.AccountRepository;
import com.digitalbank.shared.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StatementService {

    // The id breaks ties between movements with the same timestamp, so pages never overlap
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final AccountRepository accountRepository;
    private final MovementRepository movementRepository;

    public StatementService(AccountRepository accountRepository, MovementRepository movementRepository) {
        this.accountRepository = accountRepository;
        this.movementRepository = movementRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<StatementEntryResponse> statementOf(UUID accountId, int page, int size) {
        if (!accountRepository.existsById(accountId)) {
            throw new AccountNotFoundException(accountId);
        }
        return PageResponse.from(movementRepository.findByAccountId(accountId, PageRequest.of(page, size, NEWEST_FIRST))
                .map(StatementEntryResponse::from));
    }
}
