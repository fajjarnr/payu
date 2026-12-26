-- ACCOUNT-BLINDINDEX-REINDEX-001: allow the application backfill runner to
-- claim legacy NULL-hash rows across tenants under SYSTEM context, matching
-- the profiles policy escape hatch in V112.
DROP POLICY IF EXISTS tenant_isolation_users ON users;
CREATE POLICY tenant_isolation_users ON users
    USING (current_setting('app.tenant_id', true) = 'SYSTEM'
        OR tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM'
        OR tenant_id = current_setting('app.tenant_id', true));
