package com.digitalbank;

import org.junit.jupiter.api.Test;

class DigitalBankApiApplicationIT extends AbstractIntegrationTest {

    @Test
    void reportsHealthUp() {
        restClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void servesOpenApiDocument() {
        restClient.get().uri("/v3/api-docs")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.info.title").isEqualTo("Digital Bank API")
                .jsonPath("$.info.version").isEqualTo("v1");
    }
}
