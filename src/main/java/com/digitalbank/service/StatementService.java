package com.digitalbank.service;

import java.util.UUID;

import com.digitalbank.dto.SliceResponse;
import com.digitalbank.dto.StatementEntryResponse;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.repository.AccountRepository;
import com.digitalbank.repository.MovementRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StatementService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final AccountRepository accountRepository;
    private final MovementRepository movementRepository;

    public StatementService(AccountRepository accountRepository, MovementRepository movementRepository) {
        this.accountRepository = accountRepository;
        this.movementRepository = movementRepository;
    }

    @Transactional(readOnly = true)
    public SliceResponse<StatementEntryResponse> statementOf(UUID accountId, int page, int size) {
        if (!accountRepository.existsById(accountId)) {
            throw new AccountNotFoundException(accountId);
        }
        PageRequest pageRequest = PageRequest.of(page, size, NEWEST_FIRST);
        return SliceResponse.from(movementRepository.findByAccountId(accountId, pageRequest)
                .map(StatementEntryResponse::from));
    }
}
