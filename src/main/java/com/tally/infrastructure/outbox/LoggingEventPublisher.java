package com.tally.infrastructure.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Default publisher: structured log line per event. Production deployments register a broker-backed {@code @Primary} bean. */
@Component
class LoggingEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger("tally.events");

    @Override
    public void publish(OutboxEvent event) {
        log.info("event {} {} aggregate={} payload={}", event.id(), event.eventType(), event.aggregateId(), event.payload());
    }
}
