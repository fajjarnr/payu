-- V115: NIK blind-index parity for profiles (ACCOUNT-PROFILE-NIK-PARITY-001)
-- V1 created profiles.nik with an inline global UNIQUE (constraint
-- profiles_nik_key); V5 widened the column for AES-GCM ciphertext and its
-- "DROP INDEX uq_profiles_nik" named an index no migration ever created, so
-- the constraint survived — but on random-IV ciphertext it can never match,
-- making it inert while blocking the tenant-scoped semantics users need.
-- Mirror V105 (users): deterministic HMAC blind index + composite partial
-- unique on (tenant_id, nik_hash). Service layer enforces duplicate
-- rejection with the same predicate (loop-25 lesson: explicit > session filter).
--
-- Backfill note: computing nik_hash requires plaintext, which migrations
-- cannot read (nik is encrypted). Existing rows (incl. V113 seeds) keep
-- nik_hash NULL, are excluded from the partial index and invisible to the
-- service check — the same plaintext NIK can be registered once for such a
-- legacy row. No production data exists yet (ACCOUNT-007); dev data is
-- disposable. A re-index runner must land before any prod data migration.

ALTER TABLE profiles DROP CONSTRAINT profiles_nik_key;
ALTER TABLE profiles ADD COLUMN IF NOT EXISTS nik_hash VARCHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS uq_profiles_nik_hash
    ON profiles(tenant_id, nik_hash) WHERE nik_hash IS NOT NULL;

COMMENT ON COLUMN profiles.nik_hash IS 'HMAC-SHA256 blind index over normalized NIK for equality lookup/uniqueness';
