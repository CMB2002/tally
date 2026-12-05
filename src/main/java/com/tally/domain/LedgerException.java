package com.tally.domain;

import java.util.UUID;

/**
 * Every business-rule violation the ledger can raise.
 *
 * <p>The hierarchy is sealed, so the web layer maps it to HTTP responses with an exhaustive pattern-matching
 * {@code switch}: adding a new failure mode will not compile until it has an HTTP mapping.
 */
public abstract sealed class LedgerException extends RuntimeException {

    private LedgerException(String message) {
        super(message);
    }

    public static final class AccountNotFound extends LedgerException {
        private final UUID accountId;

        public AccountNotFound(UUID accountId) {
            super("account %s does not exist".formatted(accountId));
            this.accountId = accountId;
        }

        public UUID accountId() {
            return accountId;
        }
    }

    public static final class TransferNotFound extends LedgerException {
        public TransferNotFound(UUID transferId) {
            super("transfer %s does not exist".formatted(transferId));
        }
    }

    public static final class InsufficientFunds extends LedgerException {
        public InsufficientFunds(UUID accountId, Money balance, Money requested) {
            super("account %s has %s available, %s requested".formatted(accountId, balance, requested));
        }
    }

    public static final class CurrencyMismatch extends LedgerException {
        public CurrencyMismatch(UUID accountId, String accountCurrency, String requestedCurrency) {
            super("account %s holds %s, cannot post %s".formatted(accountId, accountCurrency, requestedCurrency));
        }
    }

    public static final class UnsupportedCurrency extends LedgerException {
        public UnsupportedCurrency(String currency) {
            super("currency %s is not supported by this ledger".formatted(currency));
        }
    }

    public static final class AccountNotActive extends LedgerException {
        public AccountNotActive(UUID accountId, AccountStatus status) {
            super("account %s is %s".formatted(accountId, status));
        }
    }

    public static final class SameAccountTransfer extends LedgerException {
        public SameAccountTransfer(UUID accountId) {
            super("source and target are the same account %s".formatted(accountId));
        }
    }

    public static final class IdempotencyKeyReused extends LedgerException {
        public IdempotencyKeyReused(String key) {
            super("idempotency key '%s' was already used with a different request".formatted(key));
        }
    }

    public static final class InvalidStateTransition extends LedgerException {
        public InvalidStateTransition(UUID accountId, AccountStatus from, AccountStatus to) {
            super("account %s cannot move from %s to %s".formatted(accountId, from, to));
        }
    }
}
