INSERT INTO users (username, password, enabled)
SELECT
    'analytics-admin',
    '{bcrypt}$2a$10$t0zzbUnzHh9jNBRlE0L8qOyyZF5.c3yTI6ngUkuwCybsqfPBNo1vG',
    true
WHERE NOT EXISTS (SELECT 1 FROM users WHERE username = 'analytics-admin');

INSERT INTO authorities (username, authority)
SELECT 'analytics-admin', 'ROLE_ADMIN'
WHERE NOT EXISTS (
    SELECT 1 FROM authorities WHERE username = 'analytics-admin' AND authority = 'ROLE_ADMIN'
);
