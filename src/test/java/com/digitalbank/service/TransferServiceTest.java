package com.digitalbank.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.digitalbank.dto.TransferRequest;
import com.digitalbank.dto.TransferResponse;
import com.digitalbank.entity.Account;
import com.digitalbank.entity.Movement;
import com.digitalbank.entity.MovementType;
import com.digitalbank.entity.OutboxEvent;
import com.digitalbank.entity.Transfer;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.exception.IdempotencyKeyConflictException;
import com.digitalbank.exception.InsufficientBalanceException;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final String KEY = "c5b4ad1e-0d3a-4f8e-9c43-7f0b5e3c2a11";

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private MovementRepository movementRepository;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private TransferService transferService;

    @Captor
    private ArgumentCaptor<List<Movement>> movements;

    private final Account ana = new Account("Ana Souza", new BigDecimal("100.00"));
    private final Account bruno = new Account("Bruno Lima", new BigDecimal("50.00"));

    @BeforeEach
    void setUp() {
        transferService = new TransferService(accountRepository, transferRepository, movementRepository,
                outboxEventRepository, jsonMapper);
    }

    @Test
    void movesMoneyAndRecordsTransferWithBothMovements() {
        givenExisting(ana, bruno);
        when(transferRepository.saveAndFlush(any(Transfer.class))).then(returnsFirstArg());

        TransferOutcome outcome = transferService.transfer(KEY, request(ana, bruno, "30"));

        assertThat(ana.getBalance()).isEqualTo("70.00");
        assertThat(bruno.getBalance()).isEqualTo("80.00");

        ArgumentCaptor<Transfer> transfer = ArgumentCaptor.forClass(Transfer.class);
        verify(transferRepository).saveAndFlush(transfer.capture());
        assertThat(transfer.getValue().getIdempotencyKey()).isEqualTo(KEY);
        assertThat(outcome).isEqualTo(new Created(TransferResponse.from(transfer.getValue())));
        TransferResponse response = outcome.transfer();
        assertThat(response.amount()).isEqualTo("30.00");

        assertThat(savedMovements())
                .extracting(Movement::getAccountId, Movement::getType, Movement::getAmount,
                        Movement::getBalanceAfter, Movement::getCounterpartyAccountId, Movement::getTransferId)
                .containsExactly(
                        tuple(ana.getId(), MovementType.DEBIT, money("30.00"), money("70.00"), bruno.getId(), response.id()),
                        tuple(bruno.getId(), MovementType.CREDIT, money("30.00"), money("80.00"), ana.getId(), response.id()));
    }

    @Test
    void recordsTransferCompletedEventInTheOutbox() {
        givenExisting(ana, bruno);
        when(transferRepository.saveAndFlush(any(Transfer.class))).then(returnsFirstArg());

        TransferResponse transfer = transferService.transfer(KEY, request(ana, bruno, "30")).transfer();

        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(saved.capture());
        OutboxEvent event = saved.getValue();
        assertThat(event)
                .extracting(OutboxEvent::getAggregateType, OutboxEvent::getAggregateId, OutboxEvent::getEventType)
                .containsExactly("Transfer", transfer.id(), "TransferCompleted");
        assertThat(jsonMapper.readValue(event.getPayload(), TransferCompletedEvent.class))
                .isEqualTo(new TransferCompletedEvent(transfer.id(), ana.getId(), "Ana Souza", bruno.getId(),
                        "Bruno Lima", money("30.00"), transfer.createdAt()));
    }

    @Test
    void rejectsTransferAboveSourceBalance() {
        givenExisting(ana, bruno);

        assertThatThrownBy(() -> transferService.transfer(KEY, request(ana, bruno, "100.01")))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(ana.getBalance()).isEqualTo("100.00");
        assertThat(bruno.getBalance()).isEqualTo("50.00");
        verify(transferRepository, never()).saveAndFlush(any());
        verifyNoInteractions(movementRepository, outboxEventRepository);
    }

    @Test
    void rejectsTransferToTheSameAccount() {
        assertThatThrownBy(() -> transferService.transfer(KEY, request(ana, ana, "10.00")))
                .isInstanceOf(SameAccountTransferException.class)
                .hasMessage("Account %s cannot transfer to itself.", ana.getId());

        verifyNoInteractions(accountRepository, transferRepository, movementRepository, outboxEventRepository);
    }

    @Test
    void failsWhenAnAccountDoesNotExist() {
        UUID unknownId = UUID.fromString("99999999-9999-9999-9999-999999999999");
        lenient().when(accountRepository.findByIdForUpdate(bruno.getId())).thenReturn(Optional.of(bruno));
        TransferRequest request = new TransferRequest(unknownId, bruno.getId(), BigDecimal.TEN);

        assertThatThrownBy(() -> transferService.transfer(KEY, request))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Account %s not found.", unknownId);

        assertThat(bruno.getBalance()).isEqualTo("50.00");
        verifyNoInteractions(transferRepository, movementRepository, outboxEventRepository);
    }

    @Test
    void locksAccountsInAscendingIdOrderBeforeCheckingTheKey() {
        givenExisting(ana, bruno);
        when(transferRepository.saveAndFlush(any(Transfer.class))).then(returnsFirstArg());
        Account lower = ana.getId().compareTo(bruno.getId()) < 0 ? ana : bruno;
        Account higher = lower == ana ? bruno : ana;

        transferService.transfer("forth", request(higher, lower, "10.00"));
        transferService.transfer("back", request(lower, higher, "10.00"));

        InOrder inOrder = inOrder(accountRepository, transferRepository);
        for (String key : List.of("forth", "back")) {
            inOrder.verify(accountRepository).findByIdForUpdate(lower.getId());
            inOrder.verify(accountRepository).findByIdForUpdate(higher.getId());
            inOrder.verify(transferRepository).findByIdempotencyKey(key);
        }
    }

    @Test
    void replaysTransferAlreadyMadeWithTheSameKey() {
        givenExisting(ana, bruno);
        Transfer previous = new Transfer(KEY, ana.getId(), bruno.getId(), new BigDecimal("30.00"));
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(previous));

        TransferOutcome outcome = transferService.transfer(KEY, request(ana, bruno, "30"));

        assertThat(outcome).isEqualTo(new Replayed(TransferResponse.from(previous)));
        assertThat(ana.getBalance()).isEqualTo("100.00");
        assertThat(bruno.getBalance()).isEqualTo("50.00");
        verify(transferRepository, never()).saveAndFlush(any());
        verifyNoInteractions(movementRepository, outboxEventRepository);
    }

    @Test
    void rejectsKeyAlreadyUsedForADifferentTransfer() {
        givenExisting(ana, bruno);
        Transfer previous = new Transfer(KEY, ana.getId(), bruno.getId(), new BigDecimal("30.00"));
        when(transferRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(previous));

        assertThatThrownBy(() -> transferService.transfer(KEY, request(ana, bruno, "31.00")))
                .isInstanceOf(IdempotencyKeyConflictException.class)
                .hasMessage("Idempotency key '%s' was already used for a different transfer.", KEY);

        assertThat(ana.getBalance()).isEqualTo("100.00");
        verify(transferRepository, never()).saveAndFlush(any());
        verifyNoInteractions(movementRepository, outboxEventRepository);
    }

    @Test
    void reportsConflictWhenAConcurrentRequestTakesTheKeyFirst() {
        givenExisting(ana, bruno);
        when(transferRepository.saveAndFlush(any(Transfer.class)))
                .thenThrow(violationOf("uk_transfers_idempotency_key"));

        assertThatThrownBy(() -> transferService.transfer(KEY, request(ana, bruno, "30.00")))
                .isInstanceOf(IdempotencyKeyConflictException.class);

        verifyNoInteractions(movementRepository, outboxEventRepository);
    }

    @Test
    void doesNotReportOtherIntegrityViolationsAsKeyConflicts() {
        givenExisting(ana, bruno);
        DataIntegrityViolationException violation = violationOf("ck_accounts_balance_non_negative");
        when(transferRepository.saveAndFlush(any(Transfer.class))).thenThrow(violation);

        assertThatThrownBy(() -> transferService.transfer(KEY, request(ana, bruno, "30.00")))
                .isSameAs(violation);
    }

    @Test
    void findsTransferById() {
        Transfer transfer = new Transfer(KEY, ana.getId(), bruno.getId(), new BigDecimal("30.00"));
        when(transferRepository.findById(transfer.getId())).thenReturn(Optional.of(transfer));

        assertThat(transferService.findById(transfer.getId())).isEqualTo(TransferResponse.from(transfer));
    }

    @Test
    void failsWhenTransferDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(transferRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.findById(id))
                .isInstanceOf(TransferNotFoundException.class)
                .hasMessage("Transfer %s not found.", id);
    }

    private void givenExisting(Account... accounts) {
        for (Account account : accounts) {
            when(accountRepository.findByIdForUpdate(account.getId())).thenReturn(Optional.of(account));
        }
    }

    private static TransferRequest request(Account source, Account target, String amount) {
        return new TransferRequest(source.getId(), target.getId(), new BigDecimal(amount));
    }

    private List<Movement> savedMovements() {
        verify(movementRepository).saveAll(movements.capture());
        return movements.getValue();
    }

    private static DataIntegrityViolationException violationOf(String constraint) {
        return new DataIntegrityViolationException(constraint,
                new ConstraintViolationException(constraint, new SQLException(), constraint));
    }

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }
}
