CREATE TABLE IF NOT EXISTS hitl_approval_requests (
    tool_call_id varchar(128) NOT NULL PRIMARY KEY,
    conversation_id varchar(64) NOT NULL,
    tool_name varchar(128) NOT NULL,
    arguments_json text NOT NULL DEFAULT '{}',
    risk_tier varchar(32) NOT NULL,
    source varchar(64) NOT NULL,
    status varchar(32) NOT NULL,
    reason text DEFAULT NULL,
    allow_for_session boolean NOT NULL DEFAULT false,
    abort_turn boolean NOT NULL DEFAULT false,
    created_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at timestamp with time zone NOT NULL,
    resolved_at timestamp with time zone DEFAULT NULL
);

CREATE INDEX IF NOT EXISTS idx_hitl_approval_requests_status_expires
    ON hitl_approval_requests (status, expires_at);

CREATE INDEX IF NOT EXISTS idx_hitl_approval_requests_conv_status
    ON hitl_approval_requests (conversation_id, status);

CREATE TABLE IF NOT EXISTS oauth2_authorized_client (
    client_registration_id varchar(100) NOT NULL,
    principal_name varchar(200) NOT NULL,
    access_token_type varchar(100) NOT NULL,
    access_token_value bytea NOT NULL,
    access_token_issued_at timestamp NOT NULL,
    access_token_expires_at timestamp NOT NULL,
    access_token_scopes varchar(1000) DEFAULT NULL,
    refresh_token_value bytea DEFAULT NULL,
    refresh_token_issued_at timestamp DEFAULT NULL,
    created_at timestamp DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (client_registration_id, principal_name)
);
