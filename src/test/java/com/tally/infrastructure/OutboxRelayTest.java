package com.tally.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.tally.application.TransferCommand;
import com.tally.application.TransferService;
import com.tally.domain.Account;
import com.tally.domain.Money;
import com.tally.infrastructure.outbox.EventPublisher;
import com.tally.infrastructure.outbox.OutboxEvent;
import com.tally.infrastructure.outbox.OutboxEventRepository;
import com.tally.infrastructure.outbox.OutboxRelay;
import com.tally.support.Fixtures;
import com.tally.support.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

@IntegrationTest
@Import(OutboxRelayTest.RecordingPublisherConfig.class)
class OutboxRelayTest {

    @TestConfiguration
    static class RecordingPublisherConfig {
        @Bean
        @Primary
        RecordingPublisher recordingPublisher() {
            return new RecordingPublisher();
        }
    }

    /** Captures events; can be told to fail to exercise retry accounting. */
    static class RecordingPublisher implements EventPublisher {
        final List<OutboxEvent> published = new CopyOnWriteArrayList<>();
        volatile boolean failing;

        @Override
        public void publish(OutboxEvent event) {
            if (failing) {
                throw new IllegalStateException("broker unavailable");
            }
            published.add(event);
        }
    }

    @Autowired
    OutboxRelay relay;

    @Autowired
    OutboxEventRepository outbox;

    @Autowired
    RecordingPublisher publisher;

    @Autowired
    TransferService transfers;

    @Autowired
    Fixtures fixtures;

    @BeforeEach
    void drain() {
        publisher.failing = false;
        while (relay.relayBatch() > 0) {
            // flush events left by other test classes sharing the context
        }
        publisher.published.clear();
    }

    @Test
    void stateChangesAndEventsCommitAtomicallyThenRelayPublishesInOrder() {
        String owner = Fixtures.uniqueOwner("outbox");
        Account from = fixtures.fundedAccount(owner, "20", "USD");
        Account to = fixtures.account(owner, "USD");
        UUID transferId = transfers.execute(
                        TransferCommand.transfer(owner, Fixtures.key(), from.id(), to.id(), Money.of("3", "USD"), null))
                .transfer()
                .id();

        assertThat(outbox.findByAggregateIdOrderByCreatedAt(transferId))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.eventType()).isEqualTo("TransferPosted");
                    assertThat(e.payload()).contains("\"amount\":\"3.00\"").contains(from.id().toString());
                    assertThat(e.publishedAt()).isNull();
                });

        int sent = relay.relayBatch();

        // 2x AccountOpened, the seed deposit and the transfer itself
        assertThat(sent).isEqualTo(4);
        assertThat(publisher.published).extracting(OutboxEvent::eventType)
                .containsExactlyInAnyOrder("AccountOpened", "AccountOpened", "TransferPosted", "TransferPosted");
        assertThat(publisher.published).extracting(OutboxEvent::id).doesNotHaveDuplicates();
        assertThat(outbox.findByAggregateIdOrderByCreatedAt(transferId).getFirst().publishedAt()).isNotNull();
        assertThat(relay.relayBatch()).isZero();
    }

    @Test
    void failedPublicationsAreRetriedLater() {
        fixtures.account(Fixtures.uniqueOwner("retry"), "EUR");

        publisher.failing = true;
        assertThat(relay.relayBatch()).isZero();
        assertThat(outbox.countByPublishedAtIsNull()).isEqualTo(1);

        publisher.failing = false;
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(publisher.published.getFirst().attempts()).isEqualTo(2);
        assertThat(outbox.countByPublishedAtIsNull()).isZero();
    }
}
