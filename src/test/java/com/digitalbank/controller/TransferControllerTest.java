package com.digitalbank.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import com.digitalbank.dto.TransferRequest;
import com.digitalbank.dto.TransferResponse;
import com.digitalbank.exception.AccountNotFoundException;
import com.digitalbank.exception.BusinessException;
import com.digitalbank.exception.IdempotencyKeyConflictException;
import com.digitalbank.exception.InsufficientBalanceException;
import com.digitalbank.exception.SameAccountTransferException;
import com.digitalbank.exception.TransferNotFoundException;
import com.digitalbank.service.TransferOutcome.Created;
import com.digitalbank.service.TransferOutcome.Replayed;
import com.digitalbank.service.TransferService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@WebMvcTest(TransferController.class)
class TransferControllerTest {

    private static final String KEY = "3f1c9a7e-2b4d-4e8a-9c61-5d7b8e0f1a23";
    private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BRUNO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID TRANSFER_ID = UUID.fromString("0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10");
    private static final TransferRequest REQUEST = new TransferRequest(ANA, BRUNO, new BigDecimal("150.00"));
    private static final TransferResponse TRANSFER = new TransferResponse(
            TRANSFER_ID, ANA, BRUNO, new BigDecimal("150.00"), Instant.parse("2026-01-15T13:45:00Z"));
    private static final String TRANSFER_JSON = """
            {
              "id": "0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10",
              "sourceAccountId": "11111111-1111-1111-1111-111111111111",
              "targetAccountId": "22222222-2222-2222-2222-222222222222",
              "amount": 150.00,
              "createdAt": "2026-01-15T13:45:00Z"
            }
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private TransferService transferService;

    @Test
    void returnsCreatedWithLocationForANewTransfer() {
        when(transferService.transfer(KEY, REQUEST)).thenReturn(new Created(TRANSFER));

        assertThat(postTransfer(KEY, validBody()))
                .hasStatus(HttpStatus.CREATED)
                .hasHeader(HttpHeaders.LOCATION, "http://localhost/api/v1/transfers/" + TRANSFER_ID)
                .bodyJson().isLenientlyEqualTo(TRANSFER_JSON);
    }

    @Test
    void returnsOkWithTheOriginalTransferForAReplay() {
        when(transferService.transfer(KEY, REQUEST)).thenReturn(new Replayed(TRANSFER));

        MvcTestResult result = postTransfer(KEY, validBody());

        assertThat(result).hasStatusOk().doesNotContainHeader(HttpHeaders.LOCATION);
        assertThat(result).bodyJson().isLenientlyEqualTo(TRANSFER_JSON);
    }

    @Test
    void requiresIdempotencyKeyHeader() {
        assertThat(mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody()))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {"status": 400, "detail": "Required header 'Idempotency-Key' is not present."}
                        """);
        verifyNoInteractions(transferService);
    }

    @ParameterizedTest
    @MethodSource("invalidIdempotencyKeys")
    void rejectsInvalidIdempotencyKey(String idempotencyKey, String message) {
        assertThat(postTransfer(idempotencyKey, validBody()))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors.idempotencyKey").isEqualTo(message);
        verifyNoInteractions(transferService);
    }

    static Stream<Arguments> invalidIdempotencyKeys() {
        return Stream.of(
                arguments("   ", "must not be blank"),
                arguments("k".repeat(101), "size must be between 0 and 100"));
    }

    @Test
    void rejectsInvalidBody() {
        assertThat(postTransfer(KEY, """
                {"sourceAccountId": "11111111-1111-1111-1111-111111111111", "amount": 0}
                """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "detail": "Request validation failed.",
                          "errors": {
                            "amount": "must be greater than 0",
                            "targetAccountId": "must not be null"
                          }
                        }
                        """);
        verifyNoInteractions(transferService);
    }

    @Test
    void rejectsAmountWithFractionsOfACent() {
        assertThat(postTransfer(KEY, validBody().replace("150.00", "0.001")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors.amount")
                .isEqualTo("numeric value out of bounds (<17 digits>.<2 digits> expected)");
        verifyNoInteractions(transferService);
    }

    @Test
    void returnsNotFoundForUnknownAccount() {
        assertProblem(new AccountNotFoundException(BRUNO), HttpStatus.NOT_FOUND, "Account not found");
    }

    @Test
    void returnsConflictForKeyUsedByAnotherTransfer() {
        assertProblem(new IdempotencyKeyConflictException(KEY), HttpStatus.CONFLICT, "Idempotency key already used");
    }

    @Test
    void returnsUnprocessableContentForInsufficientBalance() {
        assertProblem(new InsufficientBalanceException(ANA), HttpStatus.UNPROCESSABLE_CONTENT, "Insufficient balance");
    }

    @Test
    void returnsUnprocessableContentForSameAccount() {
        assertProblem(new SameAccountTransferException(ANA), HttpStatus.UNPROCESSABLE_CONTENT,
                "Same source and target account");
    }

    @Test
    void returnsTransfer() {
        when(transferService.findById(TRANSFER_ID)).thenReturn(TRANSFER);

        assertThat(mvc.get().uri("/api/v1/transfers/{id}", TRANSFER_ID))
                .hasStatusOk()
                .bodyJson().isLenientlyEqualTo(TRANSFER_JSON);
    }

    @Test
    void returnsNotFoundForUnknownTransfer() {
        when(transferService.findById(TRANSFER_ID)).thenThrow(new TransferNotFoundException(TRANSFER_ID));

        assertThat(mvc.get().uri("/api/v1/transfers/{id}", TRANSFER_ID))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "title": "Transfer not found",
                          "detail": "Transfer 0f8c3a52-6d1e-4b8a-9d7e-2b1f6c4e9a10 not found."
                        }
                        """);
    }

    private void assertProblem(BusinessException exception, HttpStatus status, String title) {
        when(transferService.transfer(anyString(), any())).thenThrow(exception);

        assertThat(postTransfer(KEY, validBody()))
                .hasStatus(status)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {"title": "%s", "status": %d, "detail": "%s"}
                        """.formatted(title, status.value(), exception.getMessage()));
    }

    private MvcTestResult postTransfer(String idempotencyKey, String body) {
        return mvc.post().uri("/api/v1/transfers")
                .header(TransferController.IDEMPOTENCY_KEY, idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private static String validBody() {
        return """
                {
                  "sourceAccountId": "11111111-1111-1111-1111-111111111111",
                  "targetAccountId": "22222222-2222-2222-2222-222222222222",
                  "amount": 150.00
                }
                """;
    }
}
