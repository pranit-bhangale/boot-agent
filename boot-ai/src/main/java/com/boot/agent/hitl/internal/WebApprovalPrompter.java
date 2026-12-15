package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.ApprovalPrompter;
import com.boot.agent.hitl.api.HitlApprovalRequestedEvent;
import com.boot.agent.hitl.api.HitlProperties;
import com.boot.agent.hitl.api.ToolCallApprovalRequest;
import com.boot.agent.hitl.api.WebApprovalService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * PostgreSQL-persisted HITL {@link ApprovalPrompter} &amp; {@link WebApprovalService} with
 * Redis Pub/Sub cross-replica wakeup and DB-poll fallback. No durable state is held in memory.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "boot.agent.hitl", name = "web-approval-enabled", havingValue = "true")
class WebApprovalPrompter implements ApprovalPrompter, WebApprovalService {

    static final String REDIS_DECISION_CHANNEL = "boot:ai:hitl:decisions";

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_APPROVED_ONCE = "APPROVED_ONCE";
    private static final String STATUS_APPROVED_SESSION = "APPROVED_SESSION";
    private static final String STATUS_DENIED = "DENIED";
    private static final String STATUS_ABORTED = "ABORTED";
    private static final String STATUS_TIMED_OUT = "TIMED_OUT";

    private static final String DELETE_NON_PENDING_BY_ID_SQL = """
            DELETE FROM hitl_approval_requests
            WHERE tool_call_id = ? AND status <> 'PENDING'
            """;

    private static final String INSERT_PENDING_SQL = """
            INSERT INTO hitl_approval_requests (
                tool_call_id, conversation_id, tool_name, arguments_json,
                risk_tier, source, status, created_at, expires_at
            ) VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
            """;

    private static final String TIMEOUT_REASON = "Unable to process the request due to approval timeout.";

    private static final String EXPIRE_STALE_SQL = """
            UPDATE hitl_approval_requests
            SET status = 'TIMED_OUT',
                reason = 'Unable to process the request due to approval timeout.',
                abort_turn = false,
                resolved_at = ?
            WHERE status = 'PENDING' AND expires_at < ?
            """;

    private static final String SELECT_PENDING_ALL_SQL = """
            SELECT tool_call_id, conversation_id, tool_name, arguments_json,
                   risk_tier, source, created_at, expires_at
            FROM hitl_approval_requests
            WHERE status = 'PENDING' AND expires_at >= ?
            ORDER BY created_at ASC
            """;

    private static final String SELECT_PENDING_BY_CONV_SQL = """
            SELECT tool_call_id, conversation_id, tool_name, arguments_json,
                   risk_tier, source, created_at, expires_at
            FROM hitl_approval_requests
            WHERE conversation_id = ? AND status = 'PENDING' AND expires_at >= ?
            ORDER BY created_at ASC
            """;

    private static final String UPDATE_DECISION_SQL = """
            UPDATE hitl_approval_requests
            SET status = ?, reason = ?, allow_for_session = ?, abort_turn = ?, resolved_at = ?
            WHERE tool_call_id = ? AND status = 'PENDING' AND expires_at >= ?
            """;

    private static final String UPDATE_DECISION_BY_CONV_SQL = """
            UPDATE hitl_approval_requests
            SET status = ?, reason = ?, allow_for_session = ?, abort_turn = ?, resolved_at = ?
            WHERE tool_call_id = ? AND conversation_id = ? AND status = 'PENDING' AND expires_at >= ?
            """;

    private static final String SELECT_DECISION_SQL = """
            SELECT status, reason, allow_for_session, abort_turn
            FROM hitl_approval_requests
            WHERE tool_call_id = ?
            """;

    private static final String SELECT_STATUS_SQL = """
            SELECT status, expires_at
            FROM hitl_approval_requests
            WHERE tool_call_id = ?
            """;

    private static final String SELECT_STATUS_BY_CONV_SQL = """
            SELECT status, expires_at
            FROM hitl_approval_requests
            WHERE tool_call_id = ? AND conversation_id = ?
            """;

    private static final String MARK_TIMED_OUT_SQL = """
            UPDATE hitl_approval_requests
            SET status = 'TIMED_OUT',
                reason = 'Unable to process the request due to approval timeout.',
                abort_turn = false,
                resolved_at = ?
            WHERE tool_call_id = ? AND status = 'PENDING'
            """;

    private static final RowMapper<ToolCallApprovalRequest> REQUEST_ROW_MAPPER = (rs, rowNum) ->
            ToolCallApprovalRequest.builder()
                    .toolCallId(rs.getString("tool_call_id"))
                    .conversationId(rs.getString("conversation_id"))
                    .toolName(rs.getString("tool_name"))
                    .argumentsJson(rs.getString("arguments_json"))
                    .riskTier(rs.getString("risk_tier"))
                    .source(rs.getString("source"))
                    .createdAt(rs.getTimestamp("created_at").toInstant())
                    .expiresAt(rs.getTimestamp("expires_at").toInstant())
                    .build();

    private final JdbcTemplate jdbcTemplate;
    private final HitlProperties hitlProperties;
    private final ApplicationEventPublisher events;
    private final StringRedisTemplate redisTemplate;
    private final Map<String, CompletableFuture<ApprovalDecision>> localWaiters = new ConcurrentHashMap<>();
    private final ScheduledExecutorService waiterPoller = Executors.newSingleThreadScheduledExecutor(
            r -> Thread.ofVirtual().name("hitl-db-poller-", 0).unstarted(r)
    );

    WebApprovalPrompter(
            JdbcTemplate jdbcTemplate,
            HitlProperties hitlProperties,
            ApplicationEventPublisher events,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.hitlProperties = hitlProperties;
        this.events = events;
        this.redisTemplate = hitlProperties.redisPubsubEnabled() ? redisTemplateProvider.getIfAvailable() : null;
        this.waiterPoller.scheduleWithFixedDelay(this::pollActiveWaiters, 250, 250, TimeUnit.MILLISECONDS);
    }

    @Override
    public CompletableFuture<ApprovalDecision> promptAsync(ToolCallApprovalRequest request) {
        Instant now = request.createdAt() != null ? request.createdAt() : Instant.now();
        Instant expiresAt = request.expiresAt() != null
                ? request.expiresAt()
                : now.plus(this.hitlProperties.approvalTimeout());
        String conversationId = (request.conversationId() != null && !request.conversationId().isBlank())
                ? request.conversationId()
                : "__default__";
        ToolCallApprovalRequest normalized = request.toBuilder()
                .conversationId(conversationId)
                .createdAt(now)
                .expiresAt(expiresAt)
                .build();

        expireStalePending(now);
        this.jdbcTemplate.update(DELETE_NON_PENDING_BY_ID_SQL, normalized.toolCallId());
        this.jdbcTemplate.update(
                INSERT_PENDING_SQL,
                normalized.toolCallId(),
                normalized.conversationId(),
                normalized.toolName(),
                normalized.argumentsJson() != null ? normalized.argumentsJson() : "{}",
                normalized.riskTier() != null ? normalized.riskTier() : "EXECUTION",
                normalized.source() != null ? normalized.source() : "mcp-or-local",
                Timestamp.from(now),
                Timestamp.from(expiresAt)
        );

        CompletableFuture<ApprovalDecision> future = new CompletableFuture<>();
        this.localWaiters.put(normalized.toolCallId(), future);
        future.whenComplete((decision, ex) -> {
            this.localWaiters.remove(normalized.toolCallId(), future);
            if (ex != null) {
                this.jdbcTemplate.update(MARK_TIMED_OUT_SQL, Timestamp.from(Instant.now()), normalized.toolCallId());
            }
        });

        this.events.publishEvent(new HitlApprovalRequestedEvent(normalized));
        return future;
    }

    @Override
    public List<ToolCallApprovalRequest> listPending() {
        Instant now = Instant.now();
        expireStalePending(now);
        return this.jdbcTemplate.query(SELECT_PENDING_ALL_SQL, REQUEST_ROW_MAPPER, Timestamp.from(now));
    }

    @Override
    public List<ToolCallApprovalRequest> listPendingForConversation(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return List.of();
        }
        Instant now = Instant.now();
        expireStalePending(now);
        return this.jdbcTemplate.query(
                SELECT_PENDING_BY_CONV_SQL,
                REQUEST_ROW_MAPPER,
                conversationId.trim(),
                Timestamp.from(now)
        );
    }

    @Override
    public boolean submitDecision(String toolCallId, ApprovalDecision decision) {
        return submitDecisionWithStatus(toolCallId, decision) == DecisionStatus.APPLIED;
    }

    @Override
    public boolean submitDecisionForConversation(String conversationId, String toolCallId, ApprovalDecision decision) {
        return submitDecisionForConversationWithStatus(conversationId, toolCallId, decision) == DecisionStatus.APPLIED;
    }

    @Override
    public DecisionStatus submitDecisionWithStatus(String toolCallId, ApprovalDecision decision) {
        return applyDecision(null, toolCallId, decision);
    }

    @Override
    public DecisionStatus submitDecisionForConversationWithStatus(
            String conversationId,
            String toolCallId,
            ApprovalDecision decision
    ) {
        if (conversationId == null || conversationId.isBlank()) {
            return DecisionStatus.NOT_FOUND;
        }
        return applyDecision(conversationId.trim(), toolCallId, decision);
    }

    void onDecisionSignal(String toolCallId) {
        if (toolCallId == null || toolCallId.isBlank()) return;
        resolveWaiterFromDatabase(toolCallId.trim());
    }

    private DecisionStatus applyDecision(String requiredConversationId, String toolCallId, ApprovalDecision decision) {
        if (toolCallId == null || toolCallId.isBlank()) return DecisionStatus.NOT_FOUND;
        String trimmedId = toolCallId.trim();
        ApprovalDecision effective = decision != null ? decision : ApprovalDecision.deny("Empty operator decision.");
        Instant now = Instant.now();
        expireStalePending(now);
        String status = toStatus(effective);
        int updated = requiredConversationId == null
                ? this.jdbcTemplate.update(
                UPDATE_DECISION_SQL,
                status,
                effective.reason(),
                effective.allowForSession(),
                effective.abortTurn(),
                Timestamp.from(now),
                trimmedId,
                Timestamp.from(now)
        )
                : this.jdbcTemplate.update(
                UPDATE_DECISION_BY_CONV_SQL,
                status,
                effective.reason(),
                effective.allowForSession(),
                effective.abortTurn(),
                Timestamp.from(now),
                trimmedId,
                requiredConversationId,
                Timestamp.from(now)
        );
        if (updated == 0) {
            return classifyMissingOrResolved(requiredConversationId, trimmedId, now);
        }
        CompletableFuture<ApprovalDecision> local = this.localWaiters.remove(trimmedId);
        if (local != null) {
            local.complete(effective);
        }
        publishDecisionSignal(trimmedId);
        return DecisionStatus.APPLIED;
    }

    private DecisionStatus classifyMissingOrResolved(String requiredConversationId, String toolCallId, Instant now) {
        List<DecisionStatus> matches = requiredConversationId == null
                ? this.jdbcTemplate.query(
                SELECT_STATUS_SQL,
                (rs, rowNum) -> mapExistingStatus(rs.getString("status"), rs.getTimestamp("expires_at"), now),
                toolCallId
        )
                : this.jdbcTemplate.query(
                SELECT_STATUS_BY_CONV_SQL,
                (rs, rowNum) -> mapExistingStatus(rs.getString("status"), rs.getTimestamp("expires_at"), now),
                toolCallId,
                requiredConversationId
        );
        return matches.isEmpty() ? DecisionStatus.NOT_FOUND : matches.getFirst();
    }

    private static DecisionStatus mapExistingStatus(String status, Timestamp expiresAt, Instant now) {
        if (STATUS_TIMED_OUT.equals(status)) {
            return DecisionStatus.EXPIRED;
        }
        if (STATUS_PENDING.equals(status) && expiresAt != null && expiresAt.toInstant().isBefore(now)) {
            return DecisionStatus.EXPIRED;
        }
        return DecisionStatus.ALREADY_RESOLVED;
    }

    private void pollActiveWaiters() {
        if (this.localWaiters.isEmpty()) return;
        expireStalePending(Instant.now());
        for (String toolCallId : this.localWaiters.keySet()) {
            resolveWaiterFromDatabase(toolCallId);
        }
    }

    private void resolveWaiterFromDatabase(String toolCallId) {
        CompletableFuture<ApprovalDecision> waiter = this.localWaiters.get(toolCallId);
        if (waiter == null || waiter.isDone()) return;
        List<ApprovalDecision> decisions = this.jdbcTemplate.query(
                SELECT_DECISION_SQL,
                (rs, rowNum) -> {
                    String status = rs.getString("status");
                    if (STATUS_PENDING.equals(status)) return null;
                    boolean approved = STATUS_APPROVED_ONCE.equals(status) || STATUS_APPROVED_SESSION.equals(status);
                    boolean allowSession = rs.getBoolean("allow_for_session");
                    boolean abortTurn = !STATUS_TIMED_OUT.equals(status) && rs.getBoolean("abort_turn");
                    String reason = rs.getString("reason");
                    if (STATUS_TIMED_OUT.equals(status) && (reason == null || reason.isBlank())) {
                        reason = TIMEOUT_REASON;
                    }
                    return ApprovalDecision.builder()
                            .approved(approved)
                            .allowForSession(allowSession)
                            .abortTurn(abortTurn)
                            .reason(reason)
                            .build();
                },
                toolCallId
        );
        if (!decisions.isEmpty() && decisions.getFirst() != null) {
            if (this.localWaiters.remove(toolCallId, waiter)) {
                waiter.complete(decisions.getFirst());
            }
        }
    }

    private void expireStalePending(Instant now) {
        this.jdbcTemplate.update(EXPIRE_STALE_SQL, Timestamp.from(now), Timestamp.from(now));
    }

    private void publishDecisionSignal(String toolCallId) {
        if (this.redisTemplate == null) return;
        try {
            this.redisTemplate.convertAndSend(REDIS_DECISION_CHANNEL, toolCallId);
        } catch (Exception ex) {
            log.debug("[HITL] Redis Pub/Sub signal skipped (DB poller fallback active): {}", ex.getMessage());
        }
    }

    private static String toStatus(ApprovalDecision decision) {
        if (decision.abortTurn()) return STATUS_ABORTED;
        if (!decision.approved()) return STATUS_DENIED;
        return decision.allowForSession() ? STATUS_APPROVED_SESSION : STATUS_APPROVED_ONCE;
    }

    @PreDestroy
    void shutdown() {
        this.waiterPoller.shutdownNow();
    }
}
