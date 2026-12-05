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
 * One side of a double-entry posting. Every transfer produces exactly one DEBIT and one CREDIT of equal
 * amount, and each entry records the account's running balance after it was applied (an audit trail
 * that can be replayed to rebuild any balance at any point in time).
 */
@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    private UUID id;

    @Column(name = "transfer_id", nullable = false)
    private UUID transferId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 6)
    private EntryDirection direction;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "balance_after", nullable = false, precision = 19, scale = 4)
    private BigDecimal balanceAfter;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntry() {
        // for JPA
    }

    private LedgerEntry(UUID transferId, Account account, EntryDirection direction, Money amount, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.transferId = transferId;
        this.accountId = account.id();
        this.direction = direction;
        this.amount = amount.amount();
        this.currency = amount.currencyCode();
        this.balanceAfter = account.balance().amount();
        this.createdAt = createdAt;
    }

    public static LedgerEntry debit(Transfer transfer, Account account) {
        return new LedgerEntry(transfer.id(), account, EntryDirection.DEBIT, transfer.amount(), transfer.createdAt());
    }

    public static LedgerEntry credit(Transfer transfer, Account account) {
        return new LedgerEntry(transfer.id(), account, EntryDirection.CREDIT, transfer.amount(), transfer.createdAt());
    }

    public UUID id() {
        return id;
    }

    public UUID transferId() {
        return transferId;
    }

    public UUID accountId() {
        return accountId;
    }

    public EntryDirection direction() {
        return direction;
    }

    public Money amount() {
        return Money.of(amount, currency);
    }

    public Money balanceAfter() {
        return Money.of(balanceAfter, currency);
    }

    public Instant createdAt() {
        return createdAt;
    }
}
