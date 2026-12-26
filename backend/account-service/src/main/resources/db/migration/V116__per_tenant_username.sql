-- ACCOUNT-TENANT-USERNAME-001: usernames are scoped per tenant.
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_username_key;
DROP INDEX IF EXISTS idx_users_username;
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_tenant_username
    ON users (tenant_id, username);
