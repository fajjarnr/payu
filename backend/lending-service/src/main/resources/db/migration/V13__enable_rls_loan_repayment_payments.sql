-- V13__enable_rls_loan_repayment_payments.sql
-- ADR-0033: loan_repayment_payments was created in V9 WITHOUT a tenant_id
-- column and never got the ENABLE+FORCE+policy treatment its sibling
-- lending tables received in V10/V12 (audit 2026-12-10: the only
-- tenant-scoped table in payu_lending with relrowsecurity=f).
-- Pattern follows V12 exactly: FORCE + SYSTEM bypass for non-tenant
-- system paths; tenant binding via TenantDataSource SET LOCAL app.tenant_id.

ALTER TABLE loan_repayment_payments ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(255) NOT NULL DEFAULT 'default';
CREATE INDEX IF NOT EXISTS idx_loan_repayment_payments_tenant_id ON loan_repayment_payments(tenant_id);

ALTER TABLE loan_repayment_payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE loan_repayment_payments FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_loan_repayment_payments ON loan_repayment_payments;
CREATE POLICY tenant_isolation_loan_repayment_payments ON loan_repayment_payments
    USING (current_setting('app.tenant_id', true) = 'SYSTEM' OR tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM' OR tenant_id = current_setting('app.tenant_id', true));
