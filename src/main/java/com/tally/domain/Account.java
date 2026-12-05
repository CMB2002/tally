package com.tally.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Aggregate root for a single-currency account. All balance changes go through {@link #debit} and
 * {@link #credit}, which enforce status, currency and overdraft rules.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    private UUID id;

    @Column(nullable = false, length = 100)
    private String owner;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private AccountType type;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private AccountStatus status;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Account() {
        // for JPA
    }

    private Account(UUID id, String owner, AccountType type, Currency currency, Instant now) {
        this.id = Objects.requireNonNull(id);
        this.owner = Objects.requireNonNull(owner);
        this.type = Objects.requireNonNull(type);
        this.currency = currency.getCurrencyCode();
        this.balance = BigDecimal.ZERO;
        this.status = AccountStatus.ACTIVE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Account openCustomerAccount(String owner, Currency currency, Instant now) {
        return new Account(UUID.randomUUID(), owner, AccountType.CUSTOMER, currency, now);
    }

    public void debit(Money amount, Instant now) {
        requirePostable(amount);
        Money next = balance().minus(amount);
        if (type == AccountType.CUSTOMER && next.isNegative()) {
            throw new LedgerException.InsufficientFunds(id, balance(), amount);
        }
        apply(next, now);
    }

    public void credit(Money amount, Instant now) {
        requirePostable(amount);
        apply(balance().plus(amount), now);
    }

    public void freeze(Instant now) {
        transition(AccountStatus.ACTIVE, AccountStatus.FROZEN, now);
    }

    public void unfreeze(Instant now) {
        transition(AccountStatus.FROZEN, AccountStatus.ACTIVE, now);
    }

    private void transition(AccountStatus from, AccountStatus to, Instant now) {
        if (type == AccountType.TREASURY || status != from) {
            throw new LedgerException.InvalidStateTransition(id, status, to);
        }
        status = to;
        updatedAt = now;
    }

    private void requirePostable(Money amount) {
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("posting amount must be positive: " + amount);
        }
        if (!currency.equals(amount.currencyCode())) {
            throw new LedgerException.CurrencyMismatch(id, currency, amount.currencyCode());
        }
        if (status != AccountStatus.ACTIVE) {
            throw new LedgerException.AccountNotActive(id, status);
        }
    }

    private void apply(Money next, Instant now) {
        balance = next.amount();
        updatedAt = now;
    }

    public Money balance() {
        return Money.of(balance, currency);
    }

    public UUID id() {
        return id;
    }

    public String owner() {
        return owner;
    }

    public AccountType type() {
        return type;
    }

    public String currency() {
        return currency;
    }

    public AccountStatus status() {
        return status;
    }

    public long version() {
        return version;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
