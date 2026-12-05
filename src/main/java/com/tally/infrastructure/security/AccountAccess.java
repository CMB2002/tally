package com.tally.infrastructure.security;

import com.tally.domain.Transfer;
import com.tally.infrastructure.persistence.AccountRepository;
import com.tally.infrastructure.persistence.TransferRepository;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Resource-level authorisation used from SpEL: {@code @PreAuthorize("@accountAccess.owns(authentication, #id)")}.
 *
 * <p>Unknown resources yield {@code false} (403) for non-admins, so an attacker cannot probe which account
 * ids exist.
 */
@Component("accountAccess")
public class AccountAccess {

    private final AccountRepository accounts;
    private final TransferRepository transfers;

    AccountAccess(AccountRepository accounts, TransferRepository transfers) {
        this.accounts = accounts;
        this.transfers = transfers;
    }

    public boolean isAdmin(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    public boolean owns(Authentication auth, UUID accountId) {
        if (isAdmin(auth)) {
            return true;
        }
        return accountId != null
                && accounts.findOwnerById(accountId).map(auth.getName()::equals).orElse(false);
    }

    public boolean canView(Authentication auth, UUID transferId) {
        if (isAdmin(auth)) {
            return true;
        }
        return transfers.findById(transferId)
                .map(t -> ownsSide(auth, t))
                .orElse(false);
    }

    private boolean ownsSide(Authentication auth, Transfer transfer) {
        return owns(auth, transfer.sourceAccountId()) || owns(auth, transfer.targetAccountId());
    }
}
