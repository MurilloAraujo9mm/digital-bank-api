package com.digitalbank.controller;

import java.net.URI;
import java.util.UUID;

import com.digitalbank.dto.TransferRequest;
import com.digitalbank.dto.TransferResponse;
import com.digitalbank.service.TransferOutcome.Created;
import com.digitalbank.service.TransferOutcome.Replayed;
import com.digitalbank.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Tag(name = "Transfers", description = "Move money between accounts")
@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @Operation(summary = "Transfer money between two accounts", description = """
            Debits the source account and credits the target account atomically. \
            Retrying with the same `Idempotency-Key` and the same body returns the original transfer \
            with status 200 instead of moving the money again.""")
    @ApiResponse(responseCode = "201", description = "Transfer completed")
    @ApiResponse(responseCode = "200", description = "Transfer already completed with this idempotency key")
    @ApiResponse(responseCode = "400", description = "Invalid request or missing Idempotency-Key", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Account not found", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Idempotency key already used for a different transfer",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Insufficient balance or same source and target account",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<TransferResponse> createTransfer(
            @Parameter(description = """
                    Client-generated key that identifies this transfer, such as a UUID. \
                    Use a new key for each transfer and repeat it only when retrying.""")
            @RequestHeader(IDEMPOTENCY_KEY) @NotBlank @Size(max = 100) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        return switch (transferService.transfer(idempotencyKey, request)) {
            case Created(TransferResponse transfer) -> ResponseEntity.created(locationOf(transfer)).body(transfer);
            case Replayed(TransferResponse transfer) -> ResponseEntity.ok(transfer);
        };
    }

    @Operation(summary = "Get a transfer")
    @ApiResponse(responseCode = "200", description = "Transfer found")
    @ApiResponse(responseCode = "404", description = "Transfer not found", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public TransferResponse getTransfer(@Parameter(description = "Transfer id") @PathVariable UUID id) {
        return transferService.findById(id);
    }

    private static URI locationOf(TransferResponse transfer) {
        return ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(transfer.id())
                .toUri();
    }
}
