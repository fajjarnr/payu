-- V11: SubscriptionChargeEntity maps charged_at (set by markSucceeded,
-- published on charge.succeeded events) but no migration ever created the
-- column. Every charge SELECT/INSERT therefore failed against real
-- PostgreSQL ("column charged_at does not exist"): subscription charging
-- has been silently broken since the entity gained the field. Additive
-- nullable column; existing rows keep NULL charged_at.
ALTER TABLE subscription_charges ADD COLUMN IF NOT EXISTS charged_at TIMESTAMP;
