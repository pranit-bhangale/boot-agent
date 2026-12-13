CREATE TABLE IF NOT EXISTS agent_sessions (
    session_id varchar(64) NOT NULL PRIMARY KEY,
    created_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at timestamp with time zone DEFAULT NULL,
    metadata_json text NOT NULL DEFAULT '{}',
    event_version bigint NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_agent_sessions_expires_at
    ON agent_sessions (expires_at);

CREATE TABLE IF NOT EXISTS agent_session_events (
    event_id varchar(64) NOT NULL PRIMARY KEY,
    session_id varchar(64) NOT NULL,
    seq bigint NOT NULL,
    event_timestamp timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    event_type varchar(64) NOT NULL,
    message_type varchar(32) DEFAULT NULL,
    message_text text DEFAULT NULL,
    payload_json text NOT NULL DEFAULT '{}',
    metadata_json text NOT NULL DEFAULT '{}',
    CONSTRAINT fk_agent_session_events_session FOREIGN KEY (session_id) REFERENCES agent_sessions (session_id) ON DELETE CASCADE,
    CONSTRAINT uq_agent_session_events_seq UNIQUE (session_id, seq)
);

CREATE INDEX IF NOT EXISTS idx_agent_session_events_session_seq
    ON agent_session_events (session_id, seq);

CREATE TABLE IF NOT EXISTS agent_chat_sessions (
    conversation_id varchar(64) NOT NULL PRIMARY KEY,
    expires_at timestamp with time zone NOT NULL,
    last_accessed_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_agent_chat_sessions_expires_at
    ON agent_chat_sessions (expires_at);

CREATE TABLE IF NOT EXISTS hitl_policy_state (
    policy_key varchar(64) NOT NULL PRIMARY KEY,
    approval_mode varchar(32) NOT NULL,
    updated_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS hitl_conversation_allowlists (
    conversation_id varchar(64) NOT NULL,
    tool_name varchar(128) NOT NULL,
    granted_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (conversation_id, tool_name)
);

CREATE TABLE IF NOT EXISTS agent_turn_sequences (
    conversation_id varchar(64) NOT NULL PRIMARY KEY,
    last_sequence integer NOT NULL DEFAULT 0,
    updated_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);
