package com.digitalbank.transfer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;

import com.digitalbank.AbstractIntegrationTest;
import com.digitalbank.account.AccountResponse;
import com.digitalbank.shared.PageResponse;
import com.digitalbank.statement.StatementEntryResponse;
import org.junit.jupiter.api.Test;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.counting;
import static java.util.stream.Collectors.groupingBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

class ConcurrentTransferIT extends AbstractIntegrationTest {

    @Test
    void concurrentDebitsNeverOverdrawTheAccount() throws Exception {
        AccountResponse payer = openAccount("Concurrent Payer", "100.00");
        AccountResponse payee = openAccount("Concurrent Payee", "0.00");
        Callable<Integer> request = () -> transferStatus(payer.id(), payee.id(), "10.00");

        List<Integer> statuses = runConcurrently(Collections.nCopies(50, request));

        assertThat(statuses.stream().collect(groupingBy(identity(), counting())))
                .containsOnly(entry(201, 10L), entry(422, 40L));
        assertThat(balanceOf(payer.id())).isEqualTo("0.00");
        assertThat(balanceOf(payee.id())).isEqualTo("100.00");
    }

    @Test
    void transfersInBothDirectionsConserveMoneyWithoutDeadlocks() throws Exception {
        AccountResponse ana = openAccount("Concurrent Ana", "100.00");
        AccountResponse bruno = openAccount("Concurrent Bruno", "100.00");
        Random random = new Random(42);
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            boolean anaPays = random.nextBoolean();
            UUID sourceId = anaPays ? ana.id() : bruno.id();
            UUID targetId = anaPays ? bruno.id() : ana.id();
            String amount = random.nextInt(1, 81) + ".00";
            requests.add(() -> transferStatus(sourceId, targetId, amount));
        }

        List<Integer> statuses = runConcurrently(requests);

        // A deadlock would surface as a 500: every request must either complete or be refused
        assertThat(statuses).isSubsetOf(201, 422);
        BigDecimal anaBalance = balanceOf(ana.id());
        BigDecimal brunoBalance = balanceOf(bruno.id());
        assertThat(anaBalance).isNotNegative();
        assertThat(brunoBalance).isNotNegative();
        assertThat(anaBalance.add(brunoBalance)).isEqualTo("200.00");

        int completed = Collections.frequency(statuses, 201);
        assertStatementReconciles(ana.id(), "100.00", anaBalance, completed);
        assertStatementReconciles(bruno.id(), "100.00", brunoBalance, completed);
    }

    private int transferStatus(UUID sourceId, UUID targetId, String amount) {
        return postTransfer(UUID.randomUUID().toString(), sourceId, targetId, amount)
                .returnResult()
                .getStatus()
                .value();
    }

    /**
     * Replays the statement from its oldest entry: every balanceAfter must follow from the one
     * before it, and the last one must be the current balance. A lost update would break the chain.
     */
    private void assertStatementReconciles(UUID accountId, String initialBalance, BigDecimal currentBalance,
            int expectedEntries) {
        List<StatementEntryResponse> entries = fullStatementOf(accountId);
        assertThat(entries).hasSize(expectedEntries);

        BigDecimal balance = new BigDecimal(initialBalance);
        for (StatementEntryResponse entry : entries.reversed()) {
            balance = switch (entry.type()) {
                case CREDIT -> balance.add(entry.amount());
                case DEBIT -> balance.subtract(entry.amount());
            };
            assertThat(entry.balanceAfter()).isEqualTo(balance);
        }
        assertThat(balance).isEqualTo(currentBalance);
    }

    private List<StatementEntryResponse> fullStatementOf(UUID accountId) {
        List<StatementEntryResponse> entries = new ArrayList<>();
        int page = 0;
        PageResponse<StatementEntryResponse> statement;
        do {
            statement = statementOf(accountId, page++, 100);
            entries.addAll(statement.content());
        } while (page < statement.totalPages());
        return entries;
    }
}
