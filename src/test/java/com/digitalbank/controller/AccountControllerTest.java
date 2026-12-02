package com.digitalbank.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.digitalbank.dto.AccountResponse;
import com.digitalbank.dto.CreateAccountRequest;
import com.digitalbank.dto.PageResponse;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.service.AccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@WebMvcTest(AccountController.class)
class AccountControllerTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final AccountResponse ANA = new AccountResponse(
            ACCOUNT_ID, "Ana Souza", new BigDecimal("1000.00"), Instant.parse("2026-01-15T13:45:00Z"));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private AccountService accountService;

    @Test
    void createsAccountAndPointsToIt() {
        when(accountService.create(new CreateAccountRequest("Ana Souza", new BigDecimal("1000.00")))).thenReturn(ANA);

        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Ana Souza", "initialBalance": 1000.00}
                        """))
                .hasStatus(HttpStatus.CREATED)
                .hasHeader(HttpHeaders.LOCATION, "http://localhost/api/v1/accounts/" + ACCOUNT_ID)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "id": "11111111-1111-1111-1111-111111111111",
                          "name": "Ana Souza",
                          "balance": 1000.00,
                          "createdAt": "2026-01-15T13:45:00Z"
                        }
                        """);
    }

    @Test
    void rejectsAccountWithoutNameOrBalance() {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "  "}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "status": 400,
                          "detail": "Request validation failed.",
                          "errors": {
                            "initialBalance": "must not be null",
                            "name": "must not be blank"
                          }
                        }
                        """);
        verifyNoInteractions(accountService);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            -0.01 | must be greater than or equal to 0
            0.001 | numeric value out of bounds (<17 digits>.<2 digits> expected)
            """)
    void rejectsInvalidInitialBalance(String initialBalance, String message) {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Ana Souza", "initialBalance": %s}
                        """.formatted(initialBalance)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors.initialBalance").isEqualTo(message);
        verifyNoInteractions(accountService);
    }

    @Test
    void returnsAccount() {
        when(accountService.findById(ACCOUNT_ID)).thenReturn(ANA);

        assertThat(mvc.get().uri("/api/v1/accounts/{id}", ACCOUNT_ID))
                .hasStatusOk()
                .bodyJson().isLenientlyEqualTo("""
                        {"id": "11111111-1111-1111-1111-111111111111", "name": "Ana Souza", "balance": 1000.00}
                        """);
    }

    @Test
    void returnsProblemWhenAccountDoesNotExist() {
        UUID unknownId = UUID.fromString("99999999-9999-9999-9999-999999999999");
        when(accountService.findById(unknownId)).thenThrow(new AccountNotFoundException(unknownId));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}", unknownId))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "title": "Account not found",
                          "status": 404,
                          "detail": "Account 99999999-9999-9999-9999-999999999999 not found."
                        }
                        """);
    }

    @Test
    void listsAccountsWithDefaultPaging() {
        when(accountService.findAll(0, 20)).thenReturn(new PageResponse<>(List.of(ANA), 0, 20, 1, 1));

        assertThat(mvc.get().uri("/api/v1/accounts"))
                .hasStatusOk()
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "content": [{"id": "11111111-1111-1111-1111-111111111111", "name": "Ana Souza"}],
                          "page": 0,
                          "size": 20,
                          "totalElements": 1,
                          "totalPages": 1
                        }
                        """);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            size | 101     | must be less than or equal to 100
            page | 1000001 | must be less than or equal to 1000000
            page | -1      | must be greater than or equal to 0
            """)
    void rejectsPagingOutOfBounds(String parameter, String value, String message) {
        assertThat(mvc.get().uri("/api/v1/accounts").param(parameter, value))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors." + parameter).isEqualTo(message);
        verifyNoInteractions(accountService);
    }
}
