package com.digitalbank.transfer;

import java.math.BigDecimal;
import java.util.UUID;

import com.digitalbank.AbstractIntegrationTest;
import com.digitalbank.account.AccountResponse;
import com.digitalbank.shared.PageResponse;
import com.digitalbank.statement.StatementEntryResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.EntityExchangeResult;

import static com.digitalbank.statement.MovementType.CREDIT;
import static com.digitalbank.statement.MovementType.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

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

        assertThat(statementOf(ana.id(), 0, 20).content())
                .extracting(StatementEntryResponse::transferId, StatementEntryResponse::type,
                        StatementEntryResponse::amount, StatementEntryResponse::balanceAfter,
                        StatementEntryResponse::counterpartyAccountId)
                .containsExactly(tuple(transfer.id(), DEBIT, money("150.50"), money("349.50"), bruno.id()));
        assertThat(statementOf(bruno.id(), 0, 20).content())
                .extracting(StatementEntryResponse::transferId, StatementEntryResponse::type,
                        StatementEntryResponse::amount, StatementEntryResponse::balanceAfter,
                        StatementEntryResponse::counterpartyAccountId)
                .containsExactly(tuple(transfer.id(), CREDIT, money("150.50"), money("250.50"), ana.id()));
    }

    @Test
    void statementListsMovementsNewestFirstInPages() {
        AccountResponse ana = openAccount("Ana Statement", "100.00");
        AccountResponse bruno = openAccount("Bruno Statement", "0.00");
        postTransfer(newKey(), ana.id(), bruno.id(), "10.00").expectStatus().isCreated();
        postTransfer(newKey(), ana.id(), bruno.id(), "20.00").expectStatus().isCreated();
        postTransfer(newKey(), bruno.id(), ana.id(), "5.00").expectStatus().isCreated();

        PageResponse<StatementEntryResponse> firstPage = statementOf(ana.id(), 0, 2);
        PageResponse<StatementEntryResponse> lastPage = statementOf(ana.id(), 1, 2);

        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(firstPage.totalPages()).isEqualTo(2);
        assertThat(firstPage.content())
                .extracting(StatementEntryResponse::type, StatementEntryResponse::amount,
                        StatementEntryResponse::balanceAfter)
                .containsExactly(
                        tuple(CREDIT, money("5.00"), money("75.00")),
                        tuple(DEBIT, money("20.00"), money("70.00")));
        assertThat(lastPage.content())
                .extracting(StatementEntryResponse::type, StatementEntryResponse::amount,
                        StatementEntryResponse::balanceAfter)
                .containsExactly(tuple(DEBIT, money("10.00"), money("90.00")));
    }

    @Test
    void returnsNotFoundForStatementOfUnknownAccount() {
        restClient.get().uri("/api/v1/accounts/{id}/statement", "99999999-9999-9999-9999-999999999999")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.title").isEqualTo("Account not found");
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

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }
}
