package com.tally.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoneyTest {

    @ParameterizedTest
    @CsvSource({"10, USD, 10.00", "10.5, EUR, 10.50", "1000, JPY, 1000", "0.1000, GBP, 0.10"})
    void normalisesToCurrencyScale(String input, String currency, String expected) {
        assertThat(Money.of(input, currency).amount()).isEqualByComparingTo(expected);
        assertThat(Money.of(input, currency).amount().toPlainString()).isEqualTo(expected);
    }

    @Test
    void rejectsSubMinorUnitPrecisionInsteadOfRounding() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Money.of("10.005", "USD"))
                .withMessageContaining("at most 2 decimal places");
        assertThatIllegalArgumentException().isThrownBy(() -> Money.of("1.5", "JPY"));
    }

    @Test
    void arithmeticIsExact() {
        Money a = Money.of("0.10", "USD");
        Money b = Money.of("0.20", "USD");
        assertThat(a.plus(b)).isEqualTo(Money.of("0.30", "USD")); // 0.1 + 0.2 == 0.3, unlike double
        assertThat(b.minus(a).minus(b).isNegative()).isTrue();
        assertThat(b.isGreaterThan(a)).isTrue();
    }

    @Test
    void refusesToMixCurrencies() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Money.of("1", "USD").plus(Money.of("1", "EUR")))
                .withMessageContaining("currency mismatch");
    }

    @Test
    void equalityIsScaleInsensitiveAfterNormalisation() {
        assertThat(new Money(new BigDecimal("5.0"), java.util.Currency.getInstance("USD")))
                .isEqualTo(Money.of("5.00", "USD"))
                .hasToString("USD 5.00");
    }
}
