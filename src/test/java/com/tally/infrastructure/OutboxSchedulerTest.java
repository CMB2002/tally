package com.tally.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.tally.infrastructure.outbox.OutboxEventRepository;
import com.tally.support.Fixtures;
import com.tally.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Exercises the real {@code @Scheduled} path end to end. Regression test: the relay used to be invoked via
 * {@code this}, bypassing the transactional proxy, so every scheduled run failed while direct calls passed.
 */
@IntegrationTest
@TestPropertySource(properties = {"tally.outbox.relay-enabled=true", "tally.outbox.poll-interval=PT0.05S"})
class OutboxSchedulerTest {

    @Autowired
    OutboxEventRepository outbox;

    @Autowired
    Fixtures fixtures;

    @Test
    void scheduledRelayDrainsTheOutbox() throws InterruptedException {
        fixtures.fundedAccount(Fixtures.uniqueOwner("sched"), "10", "GBP");

        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (outbox.countByPublishedAtIsNull() > 0 && Instant.now().isBefore(deadline)) {
            Thread.sleep(25);
        }
        assertThat(outbox.countByPublishedAtIsNull()).isZero();
    }
}
