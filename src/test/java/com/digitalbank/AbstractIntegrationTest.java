package com.digitalbank;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.digitalbank.client.NotificationClient;
import com.digitalbank.dto.AccountResponse;
import com.digitalbank.dto.CreateAccountRequest;
import com.digitalbank.dto.SliceResponse;
import com.digitalbank.dto.StatementEntryResponse;
import com.digitalbank.dto.TransferRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.connection-timeout=30000")
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected RestTestClient restClient;

    @MockitoSpyBean
    protected NotificationClient notificationClient;

    protected AccountResponse openAccount(String name, String initialBalance) {
        return restClient.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CreateAccountRequest(name, new BigDecimal(initialBalance)))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(AccountResponse.class)
                .returnResult()
                .getResponseBody();
    }

    protected BigDecimal balanceOf(UUID accountId) {
        return restClient.get().uri("/api/v1/accounts/{id}", accountId)
                .exchange()
                .expectStatus().isOk()
                .expectBody(AccountResponse.class)
                .returnResult()
                .getResponseBody()
                .balance();
    }

    protected RestTestClient.ResponseSpec postTransfer(String idempotencyKey, UUID sourceId, UUID targetId,
            String amount) {
        return restClient.post().uri("/api/v1/transfers")
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new TransferRequest(sourceId, targetId, new BigDecimal(amount)))
                .exchange();
    }

    protected SliceResponse<StatementEntryResponse> statementOf(UUID accountId, int page, int size) {
        return restClient.get()
                .uri("/api/v1/accounts/{id}/statement?page={page}&size={size}", accountId, page, size)
                .exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<SliceResponse<StatementEntryResponse>>() {
                })
                .returnResult()
                .getResponseBody();
    }

    protected static <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        }
    }
}
