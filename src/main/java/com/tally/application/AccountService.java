package com.tally.application;

import com.tally.domain.Account;
import com.tally.domain.AccountType;
import com.tally.domain.DomainEvent;
import com.tally.domain.LedgerEntry;
import com.tally.domain.LedgerException;
import com.tally.infrastructure.persistence.AccountRepository;
import com.tally.infrastructure.persistence.LedgerEntryRepository;
import java.time.Clock;
import java.util.Currency;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accounts;
    private final LedgerEntryRepository entries;
    private final DomainEventSink events;
    private final Clock clock;

    public AccountService(
            AccountRepository accounts, LedgerEntryRepository entries, DomainEventSink events, Clock clock) {
        this.accounts = accounts;
        this.entries = entries;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public Account open(String owner, String currencyCode) {
        Currency currency = Currency.getInstance(currencyCode);
        // A currency is only usable if money can enter and leave it through a treasury account.
        accounts.findFirstByTypeAndCurrency(AccountType.TREASURY, currencyCode)
                .orElseThrow(() -> new LedgerException.UnsupportedCurrency(currencyCode));

        Account account = accounts.save(Account.openCustomerAccount(owner, currency, clock.instant()));
        events.record(new DomainEvent.AccountOpened(account.id(), owner, currencyCode, account.createdAt()));
        return account;
    }

    @Transactional(readOnly = true)
    public Account get(UUID id) {
        return accounts.findById(id).orElseThrow(() -> new LedgerException.AccountNotFound(id));
    }

    @Transactional(readOnly = true)
    public Page<Account> listOwnedBy(String owner, Pageable pageable) {
        return accounts.findByOwnerAndType(owner, AccountType.CUSTOMER, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Account> listAll(Pageable pageable) {
        return accounts.findByType(AccountType.CUSTOMER, pageable);
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntry> statement(UUID id, Pageable pageable) {
        if (!accounts.existsById(id)) {
            throw new LedgerException.AccountNotFound(id);
        }
        return entries.findByAccountIdOrderByCreatedAtDescIdDesc(id, pageable);
    }

    @Transactional
    public Account freeze(UUID id) {
        return changeStatus(id, account -> account.freeze(clock.instant()));
    }

    @Transactional
    public Account unfreeze(UUID id) {
        return changeStatus(id, account -> account.unfreeze(clock.instant()));
    }

    private Account changeStatus(UUID id, Consumer<Account> transition) {
        Account account = accounts.findByIdForUpdate(id).orElseThrow(() -> new LedgerException.AccountNotFound(id));
        transition.accept(account);
        events.record(new DomainEvent.AccountStatusChanged(id, account.status(), account.updatedAt()));
        return account;
    }
}
