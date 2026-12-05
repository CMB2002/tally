package com.tally.application;

import com.tally.domain.Account;
import com.tally.domain.AccountType;
import com.tally.domain.DomainEvent;
import com.tally.domain.LedgerEntry;
import com.tally.domain.LedgerException;
import com.tally.domain.Transfer;
import com.tally.domain.TransferKind;
import com.tally.infrastructure.persistence.AccountRepository;
import com.tally.infrastructure.persistence.LedgerEntryRepository;
import com.tally.infrastructure.persistence.TransferRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Posts double-entry transfers.
 *
 * <ul>
 *   <li><b>Idempotent:</b> the (initiator, idempotency key) pair is unique. Retries return the original
 *       transfer, and reusing a key with a different payload is rejected.
 *   <li><b>Serialisable per account:</b> both accounts are locked with SELECT ... FOR UPDATE in ascending
 *       id order, so concurrent opposite-direction transfers cannot deadlock.
 *   <li><b>Atomic:</b> balance updates, both ledger entries and the outbox event commit together.
 * </ul>
 */
@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final LedgerEntryRepository entries;
    private final DomainEventSink events;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final MeterRegistry meters;

    public TransferService(
            AccountRepository accounts,
            TransferRepository transfers,
            LedgerEntryRepository entries,
            DomainEventSink events,
            PlatformTransactionManager transactionManager,
            Clock clock,
            MeterRegistry meters) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.entries = entries;
        this.events = events;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.meters = meters;
    }

    public TransferResult execute(TransferCommand command) {
        Timer.Sample sample = Timer.start(meters);
        String outcome = "rejected";
        try {
            TransferResult result = executeIdempotently(command);
            outcome = result.replayed() ? "replayed" : "posted";
            return result;
        } finally {
            sample.stop(Timer.builder("tally.transfers")
                    .description("Transfer requests by kind and outcome")
                    .tag("kind", command.kind().name().toLowerCase())
                    .tag("currency", command.amount().currencyCode())
                    .tag("outcome", outcome)
                    .register(meters));
        }
    }

    public Transfer get(UUID id) {
        return transfers.findById(id).orElseThrow(() -> new LedgerException.TransferNotFound(id));
    }

    public List<LedgerEntry> entriesOf(UUID transferId) {
        return entries.findByTransferId(transferId);
    }

    private TransferResult executeIdempotently(TransferCommand command) {
        String fingerprint = command.fingerprint();
        Optional<Transfer> previous = findPrevious(command);
        if (previous.isPresent()) {
            return replay(previous.get(), command, fingerprint);
        }
        try {
            Transfer posted = tx.execute(status -> post(command, fingerprint));
            return new TransferResult(posted, false);
        } catch (DataIntegrityViolationException race) {
            // A concurrent request with the same key committed first; our transaction rolled back.
            return findPrevious(command)
                    .map(winner -> replay(winner, command, fingerprint))
                    .orElseThrow(() -> race);
        }
    }

    private Optional<Transfer> findPrevious(TransferCommand command) {
        return transfers.findByInitiatedByAndIdempotencyKey(command.initiatedBy(), command.idempotencyKey());
    }

    private TransferResult replay(Transfer previous, TransferCommand command, String fingerprint) {
        if (!previous.requestHash().equals(fingerprint)) {
            throw new LedgerException.IdempotencyKeyReused(command.idempotencyKey());
        }
        log.info("Replayed transfer {} for idempotency key {}", previous.id(), command.idempotencyKey());
        return new TransferResult(previous, true);
    }

    private Transfer post(TransferCommand command, String fingerprint) {
        UUID sourceId = resolve(command.sourceAccountId(), command, TransferKind.DEPOSIT);
        UUID targetId = resolve(command.targetAccountId(), command, TransferKind.WITHDRAWAL);
        if (sourceId.equals(targetId)) {
            throw new LedgerException.SameAccountTransfer(sourceId);
        }

        // Global lock order: ascending account id. Prevents A->B / B->A deadlocks.
        boolean sourceFirst = sourceId.compareTo(targetId) < 0;
        Account first = lock(sourceFirst ? sourceId : targetId);
        Account second = lock(sourceFirst ? targetId : sourceId);
        Account source = sourceFirst ? first : second;
        Account target = sourceFirst ? second : first;

        Instant now = clock.instant();
        source.debit(command.amount(), now);
        target.credit(command.amount(), now);

        Transfer transfer = transfers.save(new Transfer(
                command.kind(),
                command.initiatedBy(),
                command.idempotencyKey(),
                fingerprint,
                sourceId,
                targetId,
                command.amount(),
                command.reference(),
                now));
        entries.save(LedgerEntry.debit(transfer, source));
        entries.save(LedgerEntry.credit(transfer, target));
        events.record(DomainEvent.TransferPosted.of(transfer));

        // Flush inside the transaction so a duplicate idempotency key surfaces here, not at commit time.
        transfers.flush();
        log.info("Posted {} {} {} -> {} ({})", transfer.kind(), transfer.amount(), sourceId, targetId, transfer.id());
        return transfer;
    }

    /** Fills in the treasury side for deposits (source) and withdrawals (target). */
    private UUID resolve(UUID accountId, TransferCommand command, TransferKind treasurySideFor) {
        if (command.kind() != treasurySideFor) {
            return accountId;
        }
        String currency = command.amount().currencyCode();
        return accounts.findFirstByTypeAndCurrency(AccountType.TREASURY, currency)
                .map(Account::id)
                .orElseThrow(() -> new LedgerException.UnsupportedCurrency(currency));
    }

    private Account lock(UUID id) {
        return accounts.findByIdForUpdate(id).orElseThrow(() -> new LedgerException.AccountNotFound(id));
    }
}
