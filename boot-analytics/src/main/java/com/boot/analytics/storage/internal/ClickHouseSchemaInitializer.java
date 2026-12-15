package com.boot.analytics.storage.internal;

import com.boot.analytics.shared.api.AnalyticsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Ensures ClickHouse database and analytical tables exist on startup when {@code auto-init-schema=true}.
 */
@Slf4j
@Component
@EnableConfigurationProperties(AnalyticsProperties.class)
class ClickHouseSchemaInitializer implements InitializingBean {

    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-zA-Z0-9_]{1,64}$");

    private final JdbcTemplate jdbcTemplate;
    private final AnalyticsProperties properties;
    private final AtomicBoolean initialized = new AtomicBoolean(false);

    ClickHouseSchemaInitializer(
            @Qualifier("clickHouseJdbcTemplate") JdbcTemplate jdbcTemplate,
            AnalyticsProperties properties
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    @Override
    public void afterPropertiesSet() {
        ensureSchema();
    }

    void ensureSchema() {
        if (!this.properties.clickhouse().autoInitSchema() || this.initialized.get()) return;
        String db = validateDbIdentifier(this.properties.clickhouse().database());
        try {
            this.jdbcTemplate.execute("""
                    CREATE DATABASE IF NOT EXISTS %s\
                    """.formatted(db));
            this.jdbcTemplate.execute("""
                    CREATE TABLE IF NOT EXISTS %s.agent_conversation_turns (
                        event_id String,
                        trace_id String,
                        conversation_id String,
                        turn_sequence UInt32,
                        timestamp DateTime64(3, 'UTC'),
                        end_time DateTime64(3, 'UTC'),
                        duration_ms UInt32,
                        channel LowCardinality(String),
                        final_status LowCardinality(String),
                        model LowCardinality(String),
                        llm_calls UInt16,
                        prompt_tokens UInt32,
                        completion_tokens UInt32,
                        total_tokens UInt32,
                        cache_read_tokens UInt64,
                        blocked_by_guardrail UInt8,
                        blocked_phase Nullable(String),
                        blocked_rule Nullable(String),
                        guardrail_checks UInt16,
                        aborted_by_human UInt8,
                        hitl_mode LowCardinality(String),
                        hitl_approved UInt16,
                        hitl_denied UInt16,
                        hitl_aborted UInt16,
                        tools_called Array(String),
                        user_prompt String,
                        final_response String
                    ) ENGINE = ReplacingMergeTree()
                    PARTITION BY toYYYYMM(timestamp)
                    ORDER BY (conversation_id, timestamp, trace_id)
                    """.formatted(db));
            this.jdbcTemplate.execute("""
                    CREATE TABLE IF NOT EXISTS %s.agent_trace_spans (
                        trace_id String,
                        span_id String,
                        parent_span_id Nullable(String),
                        conversation_id String,
                        span_type LowCardinality(String),
                        name String,
                        status LowCardinality(String),
                        start_time DateTime64(3, 'UTC'),
                        end_time DateTime64(3, 'UTC'),
                        duration_ms UInt32,
                        attributes_json String
                    ) ENGINE = ReplacingMergeTree()
                    PARTITION BY toYYYYMM(start_time)
                    ORDER BY (conversation_id, trace_id, start_time, span_id)
                    """.formatted(db));
            this.initialized.set(true);
            log.info("[CLICKHOUSE] [SCHEMA-READY] database={}", db);
        } catch (Exception ex) {
            log.warn("[CLICKHOUSE] [SCHEMA-DEFERRED] Could not initialize schema yet: {}", ex.getMessage());
        }
    }

    static String validateDbIdentifier(String db) {
        if (db == null || !SAFE_IDENTIFIER.matcher(db).matches()) {
            throw new IllegalArgumentException("""
                    Unsafe ClickHouse database identifier: %s\
                    """.formatted(db));
        }
        return db;
    }
}
