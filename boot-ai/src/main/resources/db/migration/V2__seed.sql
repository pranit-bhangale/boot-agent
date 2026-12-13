INSERT INTO hitl_policy_state (policy_key, approval_mode)
SELECT 'default', 'RISK_BASED'
WHERE NOT EXISTS (SELECT 1 FROM hitl_policy_state WHERE policy_key = 'default');
