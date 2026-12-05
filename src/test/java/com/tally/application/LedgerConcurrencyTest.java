package com.tally.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.tally.domain.Account;
import com.tally.domain.EntryDirection;
import com.tally.domain.LedgerEntry;
import com.tally.domain.LedgerException;
import com.tally.domain.Money;
import com.tally.infrastructure.persistence.AccountRepository;
import com.tally.infrastructure.persistence.LedgerEntryRepository;
import com.tally.support.Fixtures;
import com.tally.support.IntegrationTest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;

/**
 * Hammers the ledger from many threads and checks the accounting invariants that must hold no matter how
 * requests interleave.
 */
@IntegrationTest
class LedgerConcurrencyTest {

    @Autowired
    TransferService transfers;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    LedgerEntryRepository entryRepository;

    @Autowired
    Fixtures fixtures;

    @Test
    void concurrentTransfersPreserveMoneyAndNeverOverdraw() throws Exception {
        String owner = Fixtures.uniqueOwner("conc");
        List<Account> accounts = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            accounts.add(fixtures.fundedAccount(owner, "100.00", "EUR"));
        }
        BigDecimal before = accountRepository.sumBalancesByCurrency("EUR");

        int transfersToRun = 300;
        AtomicInteger posted = new AtomicInteger();
        AtomicInteger insufficient = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < transfersToRun; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    var rnd = ThreadLocalRandom.current();
                    Account from = accounts.get(rnd.nextInt(accounts.size()));
                    Account to;
                    do {
                        to = accounts.get(rnd.nextInt(accounts.size()));
                    } while (to == from);
                    var amount = Money.of(BigDecimal.valueOf(rnd.nextInt(1, 4000), 2), "EUR");
                    try {
                        transfers.execute(TransferCommand.transfer(owner, Fixtures.key(), from.id(), to.id(), amount, null));
                        posted.incrementAndGet();
                    } catch (LedgerException.InsufficientFunds e) {
                        insufficient.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown(); // release every thread at once for maximum contention
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(posted.get() + insufficient.get()).isEqualTo(transfersToRun);
        assertThat(posted.get()).isPositive();

        // 1. Conservation: transfers move money, they never create or destroy it.
        assertThat(accountRepository.sumBalancesByCurrency("EUR")).isEqualByComparingTo(before);

        long customerTotal = 0;
        for (Account a : accounts) {
            Account reloaded = accountRepository.findById(a.id()).orElseThrow();
            // 2. No customer balance ever goes negative.
            assertThat(reloaded.balance().isNegative()).isFalse();
            customerTotal += reloaded.balance().amount().movePointRight(2).longValueExact();

            // 3. The stored balance equals the replay of the account's ledger entries.
            var entries = entryRepository.findByAccountIdOrderByCreatedAtDescIdDesc(a.id(), Pageable.unpaged());
            BigDecimal replayed = entries.stream()
                    .map(e -> e.direction() == EntryDirection.CREDIT ? e.amount().amount() : e.amount().amount().negate())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(replayed).isEqualByComparingTo(reloaded.balance().amount());
        }
        assertThat(customerTotal).isEqualTo(6 * 100_00L);
    }

    @Test
    void sameIdempotencyKeyFromManyThreadsPostsExactlyOnce() throws Exception {
        String owner = Fixtures.uniqueOwner("idem");
        Account from = fixtures.fundedAccount(owner, "50.00", "USD");
        Account to = fixtures.account(owner, "USD");
        String key = Fixtures.key();
        var command = TransferCommand.transfer(owner, key, from.id(), to.id(), Money.of("5.00", "USD"), "once");

        Set<UUID> ids = ConcurrentHashMap.newKeySet();
        AtomicInteger fresh = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    TransferResult result = transfers.execute(command);
                    ids.add(result.transfer().id());
                    if (!result.replayed()) {
                        fresh.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(ids).hasSize(1);
        assertThat(fresh.get()).isEqualTo(1);
        assertThat(accountRepository.findById(to.id()).orElseThrow().balance()).isEqualTo(Money.of("5.00", "USD"));
        List<LedgerEntry> legs = entryRepository.findByTransferId(ids.iterator().next());
        assertThat(legs).extracting(LedgerEntry::direction)
                .containsExactlyInAnyOrder(EntryDirection.DEBIT, EntryDirection.CREDIT);
    }
}
