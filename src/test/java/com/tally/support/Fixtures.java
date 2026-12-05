package com.tally.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.tally.application.AccountService;
import com.tally.application.TransferCommand;
import com.tally.application.TransferService;
import com.tally.domain.Account;
import com.tally.domain.Money;
import java.util.UUID;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.stereotype.Component;

/** Test data builders. Every test uses fresh, unique owners so tests are independent on a shared database. */
@Component
public class Fixtures {

    private final AccountService accounts;
    private final TransferService transfers;

    public Fixtures(AccountService accounts, TransferService transfers) {
        this.accounts = accounts;
        this.transfers = transfers;
    }

    public static String uniqueOwner(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public static String key() {
        return "key-" + UUID.randomUUID();
    }

    public static JwtRequestPostProcessor user(String name) {
        return jwt().jwt(j -> j.subject(name)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    public static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    public Account account(String owner, String currency) {
        return accounts.open(owner, currency);
    }

    public Account fundedAccount(String owner, String amount, String currency) {
        Account account = accounts.open(owner, currency);
        transfers.execute(TransferCommand.deposit("admin", key(), account.id(), Money.of(amount, currency), "seed"));
        return accounts.get(account.id());
    }
}
