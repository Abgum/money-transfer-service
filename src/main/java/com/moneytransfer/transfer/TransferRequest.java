package com.moneytransfer.transfer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

import com.moneytransfer.common.iban.Ibans;
import com.moneytransfer.common.iban.ValidIban;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TransferRequest(
        @NotNull(message = "is required")
        UUID fromAccountId,

        @NotNull(message = "is required") @ValidIban
        String toIban,

        @NotNull(message = "is required")
        @DecimalMin(value = "0.01", message = "must be at least 0.01")
        @Digits(integer = 12, fraction = 2, message = "must have at most 12 integer and 2 decimal digits")
        BigDecimal amount,

        @NotNull(message = "is required") @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter code such as TRY")
        String currency,

        @Size(max = 140, message = "must be at most 140 characters")
        String description) {

    public TransferRequest {
        toIban = Ibans.normalize(toIban);
    }

    /** 100, 100.0 and 100.00 are the same amount; after validation they are brought to one form. */
    BigDecimal normalizedAmount() {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Tells whether two requests with the same Idempotency-Key really are the same request. */
    String fingerprint() {
        String canonical = String.join("|", fromAccountId.toString(), toIban,
                normalizedAmount().toPlainString(), currency, description == null ? "" : description);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every JVM provides SHA-256", ex);
        }
    }
}
