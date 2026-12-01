package com.digitalbank.service;

import java.util.UUID;

import com.digitalbank.dto.AccountResponse;
import com.digitalbank.dto.CreateAccountRequest;
import com.digitalbank.dto.PageResponse;
import com.digitalbank.entity.Account;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.repository.AccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    // The id breaks ties between equal names, so pages never overlap or skip accounts
    private static final Sort BY_NAME = Sort.by("name", "id");

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {
        Account account = accountRepository.save(new Account(request.name(), request.initialBalance()));
        log.info("Opened account {}", account.getId());
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public AccountResponse findById(UUID id) {
        return accountRepository.findById(id)
                .map(AccountResponse::from)
                .orElseThrow(() -> new AccountNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> findAll(int page, int size) {
        return PageResponse.from(accountRepository.findAll(PageRequest.of(page, size, BY_NAME)).map(AccountResponse::from));
    }
}
