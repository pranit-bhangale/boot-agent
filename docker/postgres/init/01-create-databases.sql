SELECT 'CREATE DATABASE boot_authorization OWNER ' || current_user
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'boot_authorization')\gexec

SELECT 'CREATE DATABASE boot_ai OWNER ' || current_user
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'boot_ai')\gexec

SELECT 'CREATE DATABASE boot_analytics OWNER ' || current_user
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'boot_analytics')\gexec
