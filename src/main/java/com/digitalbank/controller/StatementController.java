package com.digitalbank.controller;

import java.util.UUID;

import com.digitalbank.dto.SliceResponse;
import com.digitalbank.dto.StatementEntryResponse;
import com.digitalbank.service.StatementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Statements", description = "Money that entered and left an account")
@RestController
@RequestMapping("/api/v1/accounts/{accountId}/statement")
public class StatementController {

    private final StatementService statementService;

    public StatementController(StatementService statementService) {
        this.statementService = statementService;
    }

    @Operation(summary = "List the movements of an account, newest first")
    @ApiResponse(responseCode = "200", description = "Page of movements")
    @ApiResponse(responseCode = "400", description = "Invalid page or size", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Account not found", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public SliceResponse<StatementEntryResponse> getStatement(
            @Parameter(description = "Account id", example = "11111111-1111-1111-1111-111111111111")
            @PathVariable UUID accountId,
            @Parameter(description = "Zero-based page index")
            @RequestParam(defaultValue = "0") @PositiveOrZero @Max(1_000_000) int page,
            @Parameter(description = "Page size")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return statementService.statementOf(accountId, page, size);
    }
}
