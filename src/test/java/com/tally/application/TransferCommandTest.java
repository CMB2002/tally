package com.tally.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.tally.domain.Money;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TransferCommandTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @Test
    void fingerprintIsStableAndSensitiveToEveryField() {
        var base = TransferCommand.transfer("alice", "k1", a, b, Money.of("10", "USD"), "rent");
        assertThat(base.fingerprint())
                .hasSize(64)
                .isEqualTo(TransferCommand.transfer("alice", "k1", a, b, Money.of("10.00", "USD"), "rent").fingerprint())
                .isNotEqualTo(TransferCommand.transfer("alice", "k1", a, b, Money.of("10.01", "USD"), "rent").fingerprint())
                .isNotEqualTo(TransferCommand.transfer("alice", "k1", b, a, Money.of("10", "USD"), "rent").fingerprint())
                .isNotEqualTo(TransferCommand.transfer("alice", "k1", a, b, Money.of("10", "USD"), "food").fingerprint());
    }

    @Test
    void validatesShapePerKind() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> TransferCommand.transfer("alice", "k", a, b, Money.of("0", "USD"), null));
        assertThatNullPointerException()
                .isThrownBy(() -> TransferCommand.transfer("alice", "k", null, b, Money.of("1", "USD"), null));
        assertThatNullPointerException()
                .isThrownBy(() -> TransferCommand.deposit("admin", "k", null, Money.of("1", "USD"), null));
        assertThat(TransferCommand.withdrawal("alice", "k", a, Money.of("1", "USD"), null).targetAccountId())
                .isNull();
    }
}
