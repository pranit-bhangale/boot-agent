CREATE DATABASE IF NOT EXISTS boot_analytics;

CREATE TABLE IF NOT EXISTS boot_analytics.agent_conversation_turns
(
    event_id              String,
    trace_id              String,
    conversation_id       String,
    turn_sequence         UInt32,
    timestamp             DateTime64(3, 'UTC'),
    end_time              DateTime64(3, 'UTC'),
    duration_ms           UInt32,
    channel               LowCardinality(String),
    final_status          LowCardinality(String),
    model                 LowCardinality(String),
    llm_calls             UInt16,
    prompt_tokens         UInt32,
    completion_tokens     UInt32,
    total_tokens          UInt32,
    cache_read_tokens     UInt64,
    blocked_by_guardrail  UInt8,
    blocked_phase         Nullable(String),
    blocked_rule          Nullable(String),
    guardrail_checks      UInt16,
    aborted_by_human      UInt8,
    hitl_mode             LowCardinality(String),
    hitl_approved         UInt16,
    hitl_denied           UInt16,
    hitl_aborted          UInt16,
    tools_called          Array(String),
    user_prompt           String,
    final_response        String
)
ENGINE = ReplacingMergeTree()
PARTITION BY toYYYYMM(timestamp)
ORDER BY (conversation_id, timestamp, trace_id);

CREATE TABLE IF NOT EXISTS boot_analytics.agent_trace_spans
(
    trace_id         String,
    span_id          String,
    parent_span_id   Nullable(String),
    conversation_id  String,
    span_type        LowCardinality(String),
    name             String,
    status           LowCardinality(String),
    start_time       DateTime64(3, 'UTC'),
    end_time         DateTime64(3, 'UTC'),
    duration_ms      UInt32,
    attributes_json  String
)
ENGINE = ReplacingMergeTree()
PARTITION BY toYYYYMM(start_time)
ORDER BY (conversation_id, trace_id, start_time, span_id);
