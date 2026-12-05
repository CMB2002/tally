package com.tally.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A posted movement of money between two accounts. Immutable once written: corrections are made with a
 * compensating transfer, never by editing history.
 */
@Entity
@Table(name = "transfers")
public class Transfer {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private TransferKind kind;

    @Column(name = "initiated_by", nullable = false, length = 100)
    private String initiatedBy;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "source_account_id", nullable = false)
    private UUID sourceAccountId;

    @Column(name = "target_account_id", nullable = false)
    private UUID targetAccountId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 140)
    private String reference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Transfer() {
        // for JPA
    }

    public Transfer(
            TransferKind kind,
            String initiatedBy,
            String idempotencyKey,
            String requestHash,
            UUID sourceAccountId,
            UUID targetAccountId,
            Money amount,
            String reference,
            Instant createdAt) {
        this.id = UUID.randomUUID();
        this.kind = kind;
        this.initiatedBy = initiatedBy;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.sourceAccountId = sourceAccountId;
        this.targetAccountId = targetAccountId;
        this.amount = amount.amount();
        this.currency = amount.currencyCode();
        this.reference = reference;
        this.createdAt = createdAt;
    }

    public UUID id() {
        return id;
    }

    public TransferKind kind() {
        return kind;
    }

    public String initiatedBy() {
        return initiatedBy;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public String requestHash() {
        return requestHash;
    }

    public UUID sourceAccountId() {
        return sourceAccountId;
    }

    public UUID targetAccountId() {
        return targetAccountId;
    }

    public Money amount() {
        return Money.of(amount, currency);
    }

    public String reference() {
        return reference;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public boolean involves(UUID accountId) {
        return sourceAccountId.equals(accountId) || targetAccountId.equals(accountId);
    }
}
