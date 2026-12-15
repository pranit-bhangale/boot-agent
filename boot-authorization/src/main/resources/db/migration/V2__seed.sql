INSERT INTO boot_oauth2_resource_server (resource_server_id, scope_prefix)
SELECT 'boot-mcp', 'mcp:'
WHERE NOT EXISTS (SELECT 1 FROM boot_oauth2_resource_server WHERE resource_server_id = 'boot-mcp');

INSERT INTO boot_oauth2_resource_server (resource_server_id, scope_prefix)
SELECT 'boot-analytics', 'analytics:'
WHERE NOT EXISTS (SELECT 1 FROM boot_oauth2_resource_server WHERE resource_server_id = 'boot-analytics');

INSERT INTO boot_oauth2_client_policy (client_id, tenant_id, audiences, roles)
SELECT 'boot-ai', 'default', 'boot-mcp', 'AGENT_CLIENT'
WHERE NOT EXISTS (SELECT 1 FROM boot_oauth2_client_policy WHERE client_id = 'boot-ai');

INSERT INTO boot_oauth2_client_policy (client_id, tenant_id, audiences, roles)
SELECT 'analytics-admin', 'default', 'boot-analytics', 'ADMIN'
WHERE NOT EXISTS (SELECT 1 FROM boot_oauth2_client_policy WHERE client_id = 'analytics-admin');

INSERT INTO oauth2_registered_client (
    id,
    client_id,
    client_id_issued_at,
    client_secret,
    client_secret_expires_at,
    client_name,
    client_authentication_methods,
    authorization_grant_types,
    redirect_uris,
    post_logout_redirect_uris,
    scopes,
    client_settings,
    token_settings
)
SELECT
    '8a2027fb-3504-3452-8810-12129bd696a9',
    'boot-ai',
    CURRENT_TIMESTAMP,
    '{bcrypt}$2a$10$nrs3sHzVFBiSRMCavAZZc.be45Je7sbRVPLHUk2coUI6yYV./Isl6',
    NULL,
    '8a2027fb-3504-3452-8810-12129bd696a9',
    'client_secret_basic,client_secret_post',
    'client_credentials',
    '',
    '',
    'mcp:tools:read,mcp:tools:execute,mcp:resources:read,mcp:prompts:read',
    '{"@class":"java.util.Collections$UnmodifiableMap","settings.client.require-proof-key":false,"settings.client.require-authorization-consent":false}',
    '{"@class":"java.util.Collections$UnmodifiableMap","settings.token.reuse-refresh-tokens":true,"settings.token.x509-certificate-bound-access-tokens":false,"settings.token.id-token-signature-algorithm":["org.springframework.security.oauth2.jose.jws.SignatureAlgorithm","RS256"],"settings.token.access-token-time-to-live":["java.time.Duration",3600.000000000],"settings.token.access-token-format":{"@class":"org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat","value":"self-contained"},"settings.token.refresh-token-time-to-live":["java.time.Duration",3600.000000000],"settings.token.authorization-code-time-to-live":["java.time.Duration",300.000000000],"settings.token.device-code-time-to-live":["java.time.Duration",300.000000000]}'
WHERE NOT EXISTS (SELECT 1 FROM oauth2_registered_client WHERE id = '8a2027fb-3504-3452-8810-12129bd696a9');

INSERT INTO oauth2_registered_client (
    id,
    client_id,
    client_id_issued_at,
    client_secret,
    client_secret_expires_at,
    client_name,
    client_authentication_methods,
    authorization_grant_types,
    redirect_uris,
    post_logout_redirect_uris,
    scopes,
    client_settings,
    token_settings
)
SELECT
    'fb7537f1-4269-3310-ab84-62e5a2662b0c',
    'analytics-admin',
    CURRENT_TIMESTAMP,
    '{bcrypt}$2a$10$t0zzbUnzHh9jNBRlE0L8qOyyZF5.c3yTI6ngUkuwCybsqfPBNo1vG',
    NULL,
    'fb7537f1-4269-3310-ab84-62e5a2662b0c',
    'client_secret_basic,client_secret_post',
    'client_credentials',
    '',
    '',
    'analytics:read',
    '{"@class":"java.util.Collections$UnmodifiableMap","settings.client.require-proof-key":false,"settings.client.require-authorization-consent":false}',
    '{"@class":"java.util.Collections$UnmodifiableMap","settings.token.reuse-refresh-tokens":true,"settings.token.x509-certificate-bound-access-tokens":false,"settings.token.id-token-signature-algorithm":["org.springframework.security.oauth2.jose.jws.SignatureAlgorithm","RS256"],"settings.token.access-token-time-to-live":["java.time.Duration",3600.000000000],"settings.token.access-token-format":{"@class":"org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat","value":"self-contained"},"settings.token.refresh-token-time-to-live":["java.time.Duration",3600.000000000],"settings.token.authorization-code-time-to-live":["java.time.Duration",300.000000000],"settings.token.device-code-time-to-live":["java.time.Duration",300.000000000]}'
WHERE NOT EXISTS (SELECT 1 FROM oauth2_registered_client WHERE id = 'fb7537f1-4269-3310-ab84-62e5a2662b0c');
