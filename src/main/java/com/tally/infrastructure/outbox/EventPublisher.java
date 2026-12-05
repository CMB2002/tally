package com.tally.infrastructure.outbox;

/**
 * Delivers an outbox event to the outside world (Kafka, SNS, webhooks, ...). Must be idempotent on the
 * consumer side: delivery is at-least-once, since a crash between publish and mark-as-published replays
 * the event.
 */
public interface EventPublisher {

    void publish(OutboxEvent event);
}
