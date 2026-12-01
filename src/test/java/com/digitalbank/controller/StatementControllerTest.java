package com.digitalbank.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.digitalbank.dto.SliceResponse;
import com.digitalbank.dto.StatementEntryResponse;
import com.digitalbank.entity.MovementType;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.service.StatementService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@WebMvcTest(StatementController.class)
class StatementControllerTest {

    private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final StatementEntryResponse DEBIT = new StatementEntryResponse(
            UUID.fromString("7d2e4c1a-9b3f-4a6e-8c5d-1f0e2a3b4c5d"),
            UUID.fromString("0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10"),
            MovementType.DEBIT,
            new BigDecimal("150.00"),
            new BigDecimal("850.00"),
            UUID.fromString("22222222-2222-2222-2222-222222222222"),
            Instant.parse("2026-01-15T13:45:00Z"));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private StatementService statementService;

    @Test
    void returnsStatementWithDefaultPaging() {
        when(statementService.statementOf(ANA, 0, 20)).thenReturn(new SliceResponse<>(List.of(DEBIT), 0, 20, false));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/statement", ANA))
                .hasStatusOk()
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "content": [{
                            "id": "7d2e4c1a-9b3f-4a6e-8c5d-1f0e2a3b4c5d",
                            "transferId": "0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10",
                            "type": "DEBIT",
                            "amount": 150.00,
                            "balanceAfter": 850.00,
                            "counterpartyAccountId": "22222222-2222-2222-2222-222222222222",
                            "createdAt": "2026-01-15T13:45:00Z"
                          }],
                          "page": 0,
                          "size": 20,
                          "hasNext": false
                        }
                        """);
    }

    @Test
    void passesRequestedPage() {
        when(statementService.statementOf(ANA, 2, 100)).thenReturn(new SliceResponse<>(List.of(), 2, 100, false));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/statement", ANA).param("page", "2").param("size", "100"))
                .hasStatusOk()
                .bodyJson().isLenientlyEqualTo("""
                        {"content": [], "page": 2, "size": 100}
                        """);
    }

    @Test
    void returnsNotFoundForUnknownAccount() {
        when(statementService.statementOf(ANA, 0, 20)).thenThrow(new AccountNotFoundException(ANA));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/statement", ANA))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "title": "Account not found",
                          "status": 404,
                          "detail": "Account 11111111-1111-1111-1111-111111111111 not found."
                        }
                        """);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            size | 101     | must be less than or equal to 100
            page | 1000001 | must be less than or equal to 1000000
            """)
    void rejectsPagingOutOfBounds(String parameter, String value, String message) {
        assertThat(mvc.get().uri("/api/v1/accounts/{id}/statement", ANA).param(parameter, value))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors." + parameter).isEqualTo(message);
        verifyNoInteractions(statementService);
    }
}
