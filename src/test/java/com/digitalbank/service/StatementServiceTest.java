package com.digitalbank.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.digitalbank.dto.SliceResponse;
import com.digitalbank.dto.StatementEntryResponse;
import com.digitalbank.entity.Account;
import com.digitalbank.entity.Movement;
import com.digitalbank.entity.MovementType;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.repository.AccountRepository;
import com.digitalbank.repository.MovementRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatementServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private MovementRepository movementRepository;

    @InjectMocks
    private StatementService statementService;

    @Test
    void returnsSliceOfMovementsNewestFirst() {
        Account ana = new Account("Ana Souza", new BigDecimal("100.00"));
        Account bruno = new Account("Bruno Lima", BigDecimal.ZERO);
        ana.debit(new BigDecimal("30.00"));
        Movement debit = Movement.debit(ana, bruno, UUID.randomUUID(), new BigDecimal("30.00"));
        PageRequest expectedPage = PageRequest.of(1, 5, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        when(accountRepository.existsById(ana.getId())).thenReturn(true);
        when(movementRepository.findByAccountId(ana.getId(), expectedPage))
                .thenReturn(new SliceImpl<>(List.of(debit), expectedPage, true));

        SliceResponse<StatementEntryResponse> statement = statementService.statementOf(ana.getId(), 1, 5);

        assertThat(statement).isEqualTo(new SliceResponse<>(List.of(StatementEntryResponse.from(debit)), 1, 5, true));
        StatementEntryResponse entry = statement.content().getFirst();
        assertThat(entry.type()).isEqualTo(MovementType.DEBIT);
        assertThat(entry.balanceAfter()).isEqualTo("70.00");
        assertThat(entry.counterpartyAccountId()).isEqualTo(bruno.getId());
    }

    @Test
    void failsWhenAccountDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(accountRepository.existsById(id)).thenReturn(false);

        assertThatThrownBy(() -> statementService.statementOf(id, 0, 20))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Account %s not found.", id);

        verifyNoInteractions(movementRepository);
    }
}
