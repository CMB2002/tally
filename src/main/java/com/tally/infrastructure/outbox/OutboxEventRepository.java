package com.tally.infrastructure.outbox;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Claims the oldest unpublished events. Lock timeout -2 is Hibernate's SKIP LOCKED: on PostgreSQL
     * several relay instances can run concurrently without double-publishing or blocking each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select e from OutboxEvent e where e.publishedAt is null and e.attempts < :maxAttempts order by e.createdAt")
    List<OutboxEvent> claimBatch(@Param("maxAttempts") int maxAttempts, Pageable pageable);

    long countByPublishedAtIsNull();

    List<OutboxEvent> findByAggregateIdOrderByCreatedAt(UUID aggregateId);
}
