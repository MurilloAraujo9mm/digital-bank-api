package com.digitalbank.transfer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.digitalbank.account.Account;
import com.digitalbank.account.AccountNotFoundException;
import com.digitalbank.account.AccountRepository;
import com.digitalbank.account.InsufficientBalanceException;
import com.digitalbank.statement.Movement;
import com.digitalbank.statement.MovementRepository;
import com.digitalbank.statement.MovementType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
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

    @InjectMocks
    private TransferService transferService;

    @Captor
    private ArgumentCaptor<List<Movement>> movements;

    private final Account ana = new Account("Ana Souza", new BigDecimal("100.00"));
    private final Account bruno = new Account("Bruno Lima", new BigDecimal("50.00"));

    @Test
    void movesMoneyAndRecordsTransferWithBothMovements() {
        givenExisting(ana, bruno);
        when(transferRepository.save(any(Transfer.class))).then(returnsFirstArg());

        TransferResponse response = transferService.transfer(KEY, request(ana, bruno, "30"));

        assertThat(ana.getBalance()).isEqualTo("70.00");
        assertThat(bruno.getBalance()).isEqualTo("80.00");

        ArgumentCaptor<Transfer> transfer = ArgumentCaptor.forClass(Transfer.class);
        verify(transferRepository).save(transfer.capture());
        assertThat(transfer.getValue().getIdempotencyKey()).isEqualTo(KEY);
        assertThat(response).isEqualTo(TransferResponse.from(transfer.getValue()));
        assertThat(response.amount()).isEqualTo("30.00");

        assertThat(savedMovements())
                .extracting(Movement::getAccountId, Movement::getType, Movement::getAmount,
                        Movement::getBalanceAfter, Movement::getCounterpartyAccountId, Movement::getTransferId)
                .containsExactly(
                        tuple(ana.getId(), MovementType.DEBIT, money("30.00"), money("70.00"), bruno.getId(), response.id()),
                        tuple(bruno.getId(), MovementType.CREDIT, money("30.00"), money("80.00"), ana.getId(), response.id()));
    }

    @Test
    void rejectsTransferAboveSourceBalance() {
        givenExisting(ana, bruno);

        assertThatThrownBy(() -> transferService.transfer(KEY, request(ana, bruno, "100.01")))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(ana.getBalance()).isEqualTo("100.00");
        assertThat(bruno.getBalance()).isEqualTo("50.00");
        verifyNoInteractions(transferRepository, movementRepository);
    }

    @Test
    void rejectsTransferToTheSameAccount() {
        assertThatThrownBy(() -> transferService.transfer(KEY, request(ana, ana, "10.00")))
                .isInstanceOf(SameAccountTransferException.class)
                .hasMessage("Account %s cannot transfer to itself.", ana.getId());

        verifyNoInteractions(accountRepository, transferRepository, movementRepository);
    }

    @Test
    void failsWhenAnAccountDoesNotExist() {
        UUID unknownId = UUID.fromString("99999999-9999-9999-9999-999999999999");
        // Whether bruno is locked before the failure depends on the random ids
        lenient().when(accountRepository.findByIdForUpdate(bruno.getId())).thenReturn(Optional.of(bruno));
        TransferRequest request = new TransferRequest(unknownId, bruno.getId(), BigDecimal.TEN);

        assertThatThrownBy(() -> transferService.transfer(KEY, request))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Account %s not found.", unknownId);

        assertThat(bruno.getBalance()).isEqualTo("50.00");
        verifyNoInteractions(transferRepository, movementRepository);
    }

    @Test
    void locksAccountsInAscendingIdOrderWhateverTheDirection() {
        givenExisting(ana, bruno);
        when(transferRepository.save(any(Transfer.class))).then(returnsFirstArg());
        Account lower = ana.getId().compareTo(bruno.getId()) < 0 ? ana : bruno;
        Account higher = lower == ana ? bruno : ana;

        transferService.transfer(KEY, request(higher, lower, "10.00"));
        transferService.transfer(KEY + "-back", request(lower, higher, "10.00"));

        InOrder inOrder = inOrder(accountRepository);
        for (int i = 0; i < 2; i++) {
            inOrder.verify(accountRepository).findByIdForUpdate(lower.getId());
            inOrder.verify(accountRepository).findByIdForUpdate(higher.getId());
        }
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

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }
}
