package com.digitalbank.transfer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;

import com.digitalbank.AbstractIntegrationTest;
import com.digitalbank.account.AccountResponse;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.client.EntityExchangeResult;

import static org.assertj.core.api.Assertions.assertThat;

class IdempotencyIT extends AbstractIntegrationTest {

    @Test
    void retryReturnsTheOriginalTransferWithoutMovingMoneyAgain() {
        AccountResponse ana = openAccount("Ana Retry", "100.00");
        AccountResponse bruno = openAccount("Bruno Retry", "0.00");
        String key = UUID.randomUUID().toString();

        TransferResponse first = postTransfer(key, ana.id(), bruno.id(), "40.00")
                .expectStatus().isCreated()
                .expectBody(TransferResponse.class)
                .returnResult()
                .getResponseBody();

        postTransfer(key, ana.id(), bruno.id(), "40")
                .expectStatus().isOk()
                .expectHeader().doesNotExist("Location")
                .expectBody(TransferResponse.class).isEqualTo(first);

        assertThat(balanceOf(ana.id())).isEqualTo("60.00");
        assertThat(balanceOf(bruno.id())).isEqualTo("40.00");
    }

    @Test
    void rejectsKeyReusedForADifferentTransfer() {
        AccountResponse ana = openAccount("Ana Reuse", "100.00");
        AccountResponse bruno = openAccount("Bruno Reuse", "0.00");
        String key = UUID.randomUUID().toString();
        postTransfer(key, ana.id(), bruno.id(), "40.00").expectStatus().isCreated();

        postTransfer(key, ana.id(), bruno.id(), "41.00")
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Idempotency key already used");

        assertThat(balanceOf(ana.id())).isEqualTo("60.00");
    }

    @Test
    void concurrentRetriesWithTheSameKeyMoveMoneyOnce() throws Exception {
        AccountResponse ana = openAccount("Ana Burst", "100.00");
        AccountResponse bruno = openAccount("Bruno Burst", "0.00");
        String key = UUID.randomUUID().toString();
        Callable<EntityExchangeResult<TransferResponse>> request =
                () -> postTransfer(key, ana.id(), bruno.id(), "10.00").returnResult(TransferResponse.class);

        List<EntityExchangeResult<TransferResponse>> results = runConcurrently(Collections.nCopies(20, request));

        assertThat(results).extracting(result -> result.getStatus().value())
                .containsOnlyOnce(201)
                .containsOnly(201, 200);
        assertThat(results).extracting(result -> result.getResponseBody().id())
                .containsOnly(results.getFirst().getResponseBody().id());
        assertThat(balanceOf(ana.id())).isEqualTo("90.00");
        assertThat(balanceOf(bruno.id())).isEqualTo("10.00");
    }

    @Test
    void concurrentRequestsReusingAKeyForOtherAccountsCreateOneTransfer() throws Exception {
        // Disjoint account pairs share no lock, so the requests race to insert the key and the
        // unique index decides which one wins
        String key = UUID.randomUUID().toString();
        List<AccountResponse> sources = openAccounts("Source", 10, "50.00");
        List<AccountResponse> targets = openAccounts("Target", 10, "0.00");
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            UUID sourceId = sources.get(i).id();
            UUID targetId = targets.get(i).id();
            requests.add(() -> postTransfer(key, sourceId, targetId, "50.00").returnResult().getStatus().value());
        }

        List<Integer> statuses = runConcurrently(requests);

        assertThat(statuses).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(targets).extracting(target -> balanceOf(target.id()))
                .filteredOn(balance -> balance.signum() > 0)
                .containsExactly(new BigDecimal("50.00"));
    }

    private List<AccountResponse> openAccounts(String prefix, int count, String initialBalance) {
        return IntStream.range(0, count).mapToObj(i -> openAccount(prefix + " " + i, initialBalance)).toList();
    }
}
