package com.tally.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Currency;
import org.junit.jupiter.api.Test;

class AccountTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private final Account account = Account.openCustomerAccount("alice", Currency.getInstance("USD"), NOW);

    @Test
    void opensActiveWithZeroBalance() {
        assertThat(account.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.balance()).isEqualTo(Money.of("0", "USD"));
        assertThat(account.type()).isEqualTo(AccountType.CUSTOMER);
    }

    @Test
    void creditsAndDebits() {
        account.credit(Money.of("100", "USD"), NOW);
        account.debit(Money.of("30.25", "USD"), NOW);
        assertThat(account.balance()).isEqualTo(Money.of("69.75", "USD"));
    }

    @Test
    void customerAccountsCannotOverdraw() {
        account.credit(Money.of("10", "USD"), NOW);
        assertThatThrownBy(() -> account.debit(Money.of("10.01", "USD"), NOW))
                .isInstanceOf(LedgerException.InsufficientFunds.class);
        assertThat(account.balance()).isEqualTo(Money.of("10", "USD"));
    }

    @Test
    void rejectsWrongCurrencyAndNonPositiveAmounts() {
        assertThatThrownBy(() -> account.credit(Money.of("1", "EUR"), NOW))
                .isInstanceOf(LedgerException.CurrencyMismatch.class);
        assertThatIllegalArgumentException().isThrownBy(() -> account.credit(Money.of("0", "USD"), NOW));
    }

    @Test
    void frozenAccountsRejectPostingsUntilUnfrozen() {
        account.freeze(NOW);
        assertThatThrownBy(() -> account.credit(Money.of("1", "USD"), NOW))
                .isInstanceOf(LedgerException.AccountNotActive.class);
        assertThatThrownBy(() -> account.freeze(NOW)).isInstanceOf(LedgerException.InvalidStateTransition.class);

        account.unfreeze(NOW);
        account.credit(Money.of("1", "USD"), NOW);
        assertThat(account.balance()).isEqualTo(Money.of("1", "USD"));
    }
}
