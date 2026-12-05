package com.tally.application;

import com.tally.domain.Money;
import com.tally.domain.TransferKind;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Request to move money. For deposits the source is resolved to the treasury account, for withdrawals the
 * target is, so callers pass {@code null} for that side.
 */
public record TransferCommand(
        TransferKind kind,
        String initiatedBy,
        String idempotencyKey,
        UUID sourceAccountId,
        UUID targetAccountId,
        Money amount,
        String reference) {

    public TransferCommand {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(initiatedBy, "initiatedBy");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("amount must be positive");
        }
        switch (kind) {
            case TRANSFER -> {
                Objects.requireNonNull(sourceAccountId, "sourceAccountId");
                Objects.requireNonNull(targetAccountId, "targetAccountId");
            }
            case DEPOSIT -> Objects.requireNonNull(targetAccountId, "targetAccountId");
            case WITHDRAWAL -> Objects.requireNonNull(sourceAccountId, "sourceAccountId");
        }
    }

    public static TransferCommand transfer(
            String initiatedBy, String key, UUID source, UUID target, Money amount, String reference) {
        return new TransferCommand(TransferKind.TRANSFER, initiatedBy, key, source, target, amount, reference);
    }

    public static TransferCommand deposit(String initiatedBy, String key, UUID target, Money amount, String reference) {
        return new TransferCommand(TransferKind.DEPOSIT, initiatedBy, key, null, target, amount, reference);
    }

    public static TransferCommand withdrawal(
            String initiatedBy, String key, UUID source, Money amount, String reference) {
        return new TransferCommand(TransferKind.WITHDRAWAL, initiatedBy, key, source, null, amount, reference);
    }

    /**
     * SHA-256 over the semantic content of the request. A retry with the same idempotency key must carry
     * the same fingerprint, otherwise it is a client bug and is rejected.
     */
    public String fingerprint() {
        String canonical = String.join(
                "|",
                kind.name(),
                String.valueOf(sourceAccountId),
                String.valueOf(targetAccountId),
                amount.amount().toPlainString(),
                amount.currencyCode(),
                Objects.requireNonNullElse(reference, ""));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is mandated by the JLS platform spec", e);
        }
    }
}
