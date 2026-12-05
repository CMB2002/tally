package com.tally.domain;

import java.time.Instant;
import java.util.UUID;

/** Facts the ledger publishes to the outside world via the transactional outbox. */
public sealed interface DomainEvent {

    UUID aggregateId();

    Instant occurredAt();

    default String type() {
        return getClass().getSimpleName();
    }

    record AccountOpened(UUID aggregateId, String owner, String currency, Instant occurredAt) implements DomainEvent {}

    record AccountStatusChanged(UUID aggregateId, AccountStatus status, Instant occurredAt) implements DomainEvent {}

    record TransferPosted(
            UUID aggregateId,
            TransferKind kind,
            UUID sourceAccountId,
            UUID targetAccountId,
            String amount,
            String currency,
            Instant occurredAt)
            implements DomainEvent {

        public static TransferPosted of(Transfer transfer) {
            return new TransferPosted(
                    transfer.id(),
                    transfer.kind(),
                    transfer.sourceAccountId(),
                    transfer.targetAccountId(),
                    transfer.amount().amount().toPlainString(),
                    transfer.amount().currencyCode(),
                    transfer.createdAt());
        }
    }
}
