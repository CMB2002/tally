package com.tally.infrastructure.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodic trigger for {@link OutboxRelay}. Kept as a separate bean on purpose: calling the relay through
 * its Spring proxy (rather than via {@code this}) is what makes {@code @Transactional} take effect, and the
 * claim query requires an active transaction for its row locks.
 */
@Component
@ConditionalOnProperty(prefix = "tally.outbox", name = "relay-enabled", havingValue = "true", matchIfMissing = true)
class OutboxRelayScheduler {

    private final OutboxRelay relay;

    OutboxRelayScheduler(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${tally.outbox.poll-interval:PT1S}")
    void tick() {
        // Drain the backlog quickly after bursts instead of one batch per interval.
        while (relay.relayBatch() > 0) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
        }
    }
}
