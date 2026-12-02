package com.digitalbank.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.digitalbank.dto.AccountResponse;
import com.digitalbank.dto.CreateAccountRequest;
import com.digitalbank.dto.PageResponse;
import com.digitalbank.entity.Account;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.repository.AccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private AccountService accountService;

    @Test
    void createsAccountWithInitialBalance() {
        when(accountRepository.save(any(Account.class))).then(returnsFirstArg());

        AccountResponse response = accountService.create(
                new CreateAccountRequest("Fernanda Alves", new BigDecimal("250.5")));

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Fernanda Alves");
        assertThat(saved.getValue().getBalance()).isEqualTo("250.50");
        assertThat(response).isEqualTo(AccountResponse.from(saved.getValue()));
    }

    @Test
    void findsAccountById() {
        Account account = new Account("Ana Souza", new BigDecimal("1000.00"));
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));

        assertThat(accountService.findById(account.getId())).isEqualTo(AccountResponse.from(account));
    }

    @Test
    void failsWhenAccountDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.findById(id))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Account %s not found.", id);
    }

    @Test
    void listsAccountsOrderedByNameThenId() {
        Account ana = new Account("Ana Souza", new BigDecimal("1000.00"));
        Account bruno = new Account("Bruno Lima", new BigDecimal("500.00"));
        PageRequest expectedPage = PageRequest.of(1, 2, Sort.by("name", "id"));
        when(accountRepository.findAll(expectedPage)).thenReturn(new PageImpl<>(List.of(ana, bruno), expectedPage, 7));

        PageResponse<AccountResponse> page = accountService.findAll(1, 2);

        assertThat(page).isEqualTo(new PageResponse<>(
                List.of(AccountResponse.from(ana), AccountResponse.from(bruno)), 1, 2, 7, 4));
    }
}
