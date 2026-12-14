INSERT INTO boot_oauth2_resource_server (resource_server_id, scope_prefix)
SELECT 'boot-ai-admin', 'ai-admin:'
WHERE NOT EXISTS (SELECT 1 FROM boot_oauth2_resource_server WHERE resource_server_id = 'boot-ai-admin');

INSERT INTO boot_oauth2_client_policy (client_id, tenant_id, audiences, roles)
SELECT 'boot-ai-admin', 'default', 'boot-ai-admin', 'ADMIN'
WHERE NOT EXISTS (SELECT 1 FROM boot_oauth2_client_policy WHERE client_id = 'boot-ai-admin');
