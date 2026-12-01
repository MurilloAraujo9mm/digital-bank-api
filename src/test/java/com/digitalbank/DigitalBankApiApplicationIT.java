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
}
