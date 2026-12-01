package com.digitalbank.transfer;

import java.util.UUID;

import com.digitalbank.AbstractIntegrationTest;
import com.digitalbank.account.AccountResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.EntityExchangeResult;

import static org.assertj.core.api.Assertions.assertThat;

class TransferFlowIT extends AbstractIntegrationTest {

    @Test
    void movesMoneyBetweenAccounts() {
        AccountResponse ana = openAccount("Ana Flow", "500.00");
        AccountResponse bruno = openAccount("Bruno Flow", "100.00");

        EntityExchangeResult<TransferResponse> created = postTransfer(newKey(), ana.id(), bruno.id(), "150.5")
                .expectStatus().isCreated()
                .expectBody(TransferResponse.class)
                .returnResult();
        TransferResponse transfer = created.getResponseBody();

        assertThat(transfer).isNotNull();
        assertThat(transfer.sourceAccountId()).isEqualTo(ana.id());
        assertThat(transfer.targetAccountId()).isEqualTo(bruno.id());
        assertThat(transfer.amount()).isEqualTo("150.50");
        assertThat(balanceOf(ana.id())).isEqualTo("349.50");
        assertThat(balanceOf(bruno.id())).isEqualTo("250.50");

        restClient.get().uri(created.getResponseHeaders().getLocation())
                .exchange()
                .expectStatus().isOk()
                .expectBody(TransferResponse.class).isEqualTo(transfer);
    }

    @Test
    void rejectsTransferAboveBalanceWithoutTouchingEitherAccount() {
        AccountResponse ana = openAccount("Ana Short", "100.00");
        AccountResponse bruno = openAccount("Bruno Short", "0.00");

        postTransfer(newKey(), ana.id(), bruno.id(), "100.01")
                .expectStatus().isEqualTo(422)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Insufficient balance")
                .jsonPath("$.detail").isEqualTo(
                        "Account %s does not have enough balance for this operation.".formatted(ana.id()));

        assertThat(balanceOf(ana.id())).isEqualTo("100.00");
        assertThat(balanceOf(bruno.id())).isEqualTo("0.00");
    }

    @Test
    void rejectsTransferToUnknownAccount() {
        AccountResponse ana = openAccount("Ana Unknown", "100.00");
        UUID unknownId = UUID.fromString("99999999-9999-9999-9999-999999999999");

        postTransfer(newKey(), ana.id(), unknownId, "10.00")
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.detail").isEqualTo("Account %s not found.".formatted(unknownId));

        assertThat(balanceOf(ana.id())).isEqualTo("100.00");
    }

    @Test
    void returnsNotFoundForUnknownTransfer() {
        restClient.get().uri("/api/v1/transfers/{id}", UUID.randomUUID())
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.title").isEqualTo("Transfer not found");
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }
}
