package com.boot.authorization.audit.internal;

import com.boot.authorization.token.api.TokenIssuedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Asynchronous event listener recording OAuth2 token issuance telemetry on virtual threads.
 */
@Slf4j
@Component
class AuthAuditListener {

    private final MeterRegistry meters;

    AuthAuditListener(MeterRegistry meters) {
        this.meters = meters;
    }

    @Async
    @EventListener
    void onTokenIssued(TokenIssuedEvent event) {
        this.meters.counter(
                "boot.auth.tokens.issued",
                "client", event.clientId(),
                "grant", event.grantType()).increment();
        log.info("[AUTH-AUDIT] [TOKEN-ISSUED] client: [{}], grant: [{}], audience: [{}], scopes: [{}], at: [{}]",
                event.clientId(), event.grantType(), event.audience(), event.scopes(), event.timestamp());
    }
}
