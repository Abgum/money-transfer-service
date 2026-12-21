package com.moneytransfer.transfer;

import java.net.URI;
import java.util.UUID;

import com.moneytransfer.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transfers")
@Tag(name = "Transfers")
class TransferController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENCY_REPLAYED = "Idempotency-Replayed";

    private final TransferService transferService;

    TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @Operation(summary = "Sends money",
            description = "Repeating a request with the same Idempotency-Key does not send the money again; "
                    + "it returns the first result.")
    ResponseEntity<TransferResponse> create(
            Authentication authentication,
            @RequestHeader(IDEMPOTENCY_KEY)
            @Pattern(regexp = "[A-Za-z0-9_-]{8,100}", message = "must be 8-100 characters: letters, digits, - and _")
            String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransferResult result =
                transferService.transfer(CurrentUser.from(authentication), idempotencyKey, request);
        return ResponseEntity.created(URI.create("/api/v1/transfers/" + result.transfer().id()))
                .header(IDEMPOTENCY_REPLAYED, String.valueOf(result.replayed()))
                .body(result.transfer());
    }

    @GetMapping("/{transferId}")
    @Operation(summary = "Transfer details")
    TransferResponse get(Authentication authentication, @PathVariable UUID transferId) {
        return transferService.get(CurrentUser.from(authentication), transferId);
    }
}
