package com.digitalbank;

import java.math.BigDecimal;
import java.net.URI;

import com.digitalbank.dto.AccountResponse;
import com.digitalbank.dto.CreateAccountRequest;
import com.digitalbank.dto.PageResponse;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.EntityExchangeResult;

import static org.assertj.core.api.Assertions.assertThat;

class AccountApiIT extends AbstractIntegrationTest {

    @Test
    void createdAccountCanBeFetchedFromItsLocation() {
        EntityExchangeResult<AccountResponse> created = restClient.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CreateAccountRequest(" Fernanda Alves ", new BigDecimal("250.5")))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(AccountResponse.class)
                .returnResult();
        AccountResponse account = created.getResponseBody();
        URI location = created.getResponseHeaders().getLocation();

        assertThat(account).isNotNull();
        assertThat(account.name()).isEqualTo("Fernanda Alves");
        assertThat(account.balance()).isEqualTo("250.50");
        assertThat(account.createdAt()).isNotNull();
        assertThat(location).hasPath("/api/v1/accounts/" + account.id());

        restClient.get().uri(location)
                .exchange()
                .expectStatus().isOk()
                .expectBody(AccountResponse.class).isEqualTo(account);
    }

    @Test
    void returnsSampleAccount() {
        restClient.get().uri("/api/v1/accounts/{id}", "11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.name").isEqualTo("Ana Souza");
    }

    @Test
    void returnsNotFoundForUnknownAccount() {
        restClient.get().uri("/api/v1/accounts/{id}", "99999999-9999-9999-9999-999999999999")
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Account not found")
                .jsonPath("$.detail").isEqualTo("Account 99999999-9999-9999-9999-999999999999 not found.");
    }

    @Test
    void listsAccountsOrderedByName() {
        PageResponse<AccountResponse> page = restClient.get().uri("/api/v1/accounts?size=100")
                .exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<PageResponse<AccountResponse>>() {
                })
                .returnResult()
                .getResponseBody();

        assertThat(page).isNotNull();
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(100);
        assertThat(page.totalElements()).isGreaterThanOrEqualTo(5);
        assertThat(page.content())
                .extracting(AccountResponse::name)
                .containsSubsequence("Ana Souza", "Bruno Lima", "Carla Mendes", "Diego Rocha", "Elisa Prado");
    }
}
