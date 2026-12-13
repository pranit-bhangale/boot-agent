package com.boot.analytics.query.internal;

import com.boot.analytics.shared.api.AnalyticsSummary;
import com.boot.analytics.shared.api.TraceIngestedEvent;
import com.boot.analytics.storage.api.TraceStoragePort;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyticsLiveStreamBrokerTests {

    @Test
    void subscribesAndBroadcastsTraceIngestionEventsWithoutError() {
        TraceStoragePort storage = mock(TraceStoragePort.class);
        when(storage.getSummary()).thenReturn(AnalyticsSummary.builder()
                .totalTurns(10)
                .totalTokens(1200)
                .blockedTurns(1)
                .abortedTurns(0)
                .avgDurationMs(140.0)
                .build());

        AnalyticsLiveStreamBroker broker = new AnalyticsLiveStreamBroker(storage);
        try {
            SseEmitter emitter = broker.subscribe();
            assertThat(emitter).isNotNull();
            assertThat(broker.subscriberCount()).isEqualTo(1);

            when(storage.getSummary()).thenReturn(AnalyticsSummary.builder()
                    .totalTurns(11)
                    .totalTokens(1320)
                    .blockedTurns(1)
                    .abortedTurns(0)
                    .avgDurationMs(142.0)
                    .build());

            broker.onTraceIngested(TraceIngestedEvent.ok("trace-live", "conv-live", 4, 120));
            verify(storage, atLeastOnce()).getSummary();
        } finally {
            broker.shutdown();
            assertThat(broker.subscriberCount()).isZero();
        }
    }
}
