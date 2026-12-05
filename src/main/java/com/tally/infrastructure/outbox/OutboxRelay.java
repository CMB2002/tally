package com.tally.infrastructure.outbox;

import com.tally.config.TallyProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves committed outbox events to the {@link EventPublisher}. Each batch is claimed with SKIP LOCKED and
 * marked published in the same transaction, so concurrent relays share the work safely.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final EventPublisher publisher;
    private final TallyProperties.Outbox config;
    private final Clock clock;
    private final Counter published;
    private final Counter failed;

    OutboxRelay(
            OutboxEventRepository repository,
            EventPublisher publisher,
            TallyProperties properties,
            Clock clock,
            MeterRegistry meters) {
        this.repository = repository;
        this.publisher = publisher;
        this.config = properties.outbox();
        this.clock = clock;
        this.published = Counter.builder("tally.outbox.published").register(meters);
        this.failed = Counter.builder("tally.outbox.failed").register(meters);
        Gauge.builder("tally.outbox.pending", repository, OutboxEventRepository::countByPublishedAtIsNull)
                .description("Events waiting to be published")
                .register(meters);
    }

    /** @return number of events published in this batch */
    @Transactional
    public int relayBatch() {
        List<OutboxEvent> batch = repository.claimBatch(config.maxAttempts(), PageRequest.of(0, config.batchSize()));
        int sent = 0;
        for (OutboxEvent event : batch) {
            try {
                publisher.publish(event);
                event.markPublished(clock.instant());
                published.increment();
                sent++;
            } catch (RuntimeException e) {
                event.markFailed();
                failed.increment();
                log.warn("Failed to publish outbox event {} (attempt {})", event.id(), event.attempts(), e);
            }
        }
        return sent;
    }
}
