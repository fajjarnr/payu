-- LENDING-ACCOUNTID-SNAPSHOT-001: durable wallet account UUID snapshot.
-- Resolved once from the authenticated context (account-service
-- exactly-one-account check) and persisted so scheduler retries of
-- RECONCILIATION_REQUIRED repayments can move money without a
-- SecurityContext. Nullable: NULL = unresolved legacy row; the first
-- interactive wallet operation resolves and backfills. No SQL backfill
-- is possible (resolution needs gRPC).
ALTER TABLE loans ADD COLUMN IF NOT EXISTS account_id UUID;
ALTER TABLE paylater_accounts ADD COLUMN IF NOT EXISTS account_id UUID;
