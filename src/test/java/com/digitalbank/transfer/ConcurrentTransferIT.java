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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.counting;
import static java.util.stream.Collectors.groupingBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

class ConcurrentTransferIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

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

        // A deadlock or a lost update would show up here as a 500
        assertThat(statuses).isSubsetOf(201, 422);
        BigDecimal anaBalance = balanceOf(ana.id());
        BigDecimal brunoBalance = balanceOf(bruno.id());
        assertThat(anaBalance).isNotNegative();
        assertThat(brunoBalance).isNotNegative();
        assertThat(anaBalance.add(brunoBalance)).isEqualTo("200.00");

        long completed = statuses.stream().filter(status -> status == 201).count();
        assertThat(movementsOf(ana.id())).isEqualTo(completed);
        assertThat(movementsOf(bruno.id())).isEqualTo(completed);
    }

    private int transferStatus(UUID sourceId, UUID targetId, String amount) {
        return postTransfer(UUID.randomUUID().toString(), sourceId, targetId, amount)
                .returnResult()
                .getStatus()
                .value();
    }

    private long movementsOf(UUID accountId) {
        return jdbcClient.sql("select count(*) from movements where account_id = ?")
                .param(accountId)
                .query(Long.class)
                .single();
    }
}
