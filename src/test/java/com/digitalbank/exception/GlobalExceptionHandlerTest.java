package com.digitalbank.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;

@WebMvcTest(GlobalExceptionHandlerTest.SampleController.class)
@Import(GlobalExceptionHandlerTest.SampleController.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void returnsInvalidBodyFieldsInErrors() {
        assertThat(mvc.post().uri("/samples")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": " ", "quantity": -1}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "title": "Bad Request",
                          "status": 400,
                          "detail": "Request validation failed.",
                          "errors": {
                            "name": "must not be blank",
                            "quantity": "must be greater than or equal to 0"
                          }
                        }
                        """);
    }

    @Test
    void returnsInvalidParametersInErrors() {
        assertThat(mvc.get().uri("/samples").param("size", "500"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "detail": "Request validation failed.",
                          "errors": {"size": "must be less than or equal to 100"}
                        }
                        """);
    }

    @Test
    void keepsBodyFieldNamesWhenValidatedTogetherWithParameters() {
        assertThat(mvc.post().uri("/samples/tagged")
                .header("X-Tag", "too long")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "ok", "quantity": -1}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "detail": "Request validation failed.",
                          "errors": {
                            "quantity": "must be greater than or equal to 0",
                            "tag": "size must be between 0 and 3"
                          }
                        }
                        """);
    }

    @Test
    void mapsBusinessExceptionToItsStatusAndTitle() {
        assertThat(mvc.get().uri("/samples/42"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().isLenientlyEqualTo("""
                        {"title": "Sample not found", "status": 404, "detail": "Sample 42 not found."}
                        """);
    }

    @Test
    void hidesDetailsOfUnexpectedErrors() {
        assertThat(mvc.get().uri("/samples/broken"))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson().isLenientlyEqualTo("""
                        {"title": "Internal Server Error", "detail": "An unexpected error occurred."}
                        """);
    }

    @Test
    void asksToRetryWhenNoDatabaseConnectionIsAvailable() {
        assertThat(mvc.get().uri("/samples/busy"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .hasHeader(HttpHeaders.RETRY_AFTER, "1")
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "title": "Service Unavailable",
                          "status": 503,
                          "detail": "The service is temporarily unavailable. Please retry shortly."
                        }
                        """);
    }

    @RestController
    @RequestMapping("/samples")
    static class SampleController {

        record SampleRequest(@NotBlank String name, @PositiveOrZero int quantity) {
        }

        @PostMapping
        void create(@Valid @RequestBody SampleRequest request) {
        }

        @PostMapping("/tagged")
        void createTagged(@RequestHeader("X-Tag") @Size(max = 3) String tag, @Valid @RequestBody SampleRequest request) {
        }

        @GetMapping
        void list(@RequestParam @Max(100) int size) {
        }

        @GetMapping("/broken")
        void broken() {
            throw new IllegalStateException("connection refused by db-host:5432");
        }

        @GetMapping("/busy")
        void busy() {
            throw new CannotCreateTransactionException("Could not open JPA EntityManager for transaction");
        }

        @GetMapping("/{id}")
        void find(@PathVariable String id) {
            throw new SampleNotFoundException(id);
        }
    }

    static class SampleNotFoundException extends BusinessException {

        SampleNotFoundException(String id) {
            super(HttpStatus.NOT_FOUND, "Sample not found", "Sample %s not found.".formatted(id));
        }
    }
}
