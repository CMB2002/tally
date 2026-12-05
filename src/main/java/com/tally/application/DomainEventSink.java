package com.tally.application;

import com.tally.domain.DomainEvent;

/**
 * Port for recording domain events. Implementations must participate in the caller's transaction so that
 * an event is stored if and only if the state change that produced it commits (transactional outbox).
 */
public interface DomainEventSink {

    void record(DomainEvent event);
}
