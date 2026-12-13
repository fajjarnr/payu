import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

/**
 * Cross-domain CRUD smoke leftovers (deployed build 1.18.161).
 *
 * Realignment 2026-12-13 (harvest 2 passed / 22 failed of 24). This file
 * was a shallow duplicate layer over the dedicated per-domain specs.
 * Deleted per weaker-duplicate taxonomy (skill
 * e2e-spec-realignment-harvest §5) — each deleted flow is asserted
 * strictly stronger in its canonical spec:
 * - Account CREATE / login READ: account-crud.spec.ts (probe-proven
 *   onboarding outcomes) + money-journey.spec.ts LOGIN-J-001.
 * - Wallet & Pocket READ / CREATE pocket / UPDATE credit / freeze /
 *   close: wallet-crud.spec.ts (modal fields, type selector, balance).
 * - Transaction CREATE transfer / history / details: transfer-flow.spec.ts,
 *   transaction-crud.spec.ts, money-journey TRF-J-001..003.
 * - QRIS payment: qris-flow.spec.ts.
 * - Profile READ/UPDATE + security settings: account-crud.spec.ts
 *   READ/UPDATE (settings fields, /security MFA switch + SSO action)
 *   and settings-flow.spec.ts.
 * - Bill READ/CREATE: bill-pay-flow.spec.ts (categories, biller fields,
 *   validation, security message).
 * - Investment READ/CREATE: investment-flow.spec.ts (provisioned
 *   portfolio, buy/sell, empty states).
 * - Lending READ: lending-flow.spec.ts (tabs, credit score, limits).
 * Several deleted tests also asserted the same stale page texts
 * ("Manajemen Kantong", "Ekosistem Akun", "Keamanan & Tata Kelola",
 * Indonesian lending/bills headings) that no longer render — deployed
 * headings are "Pocket", "Pengaturan", "Lending", "Tagihan", "Investasi"
 * (page-probed 2026-12-13).
 *
 * Kept are the two areas with NO canonical spec:
 * - Cards: no dedicated card spec exists. Kept tests assert control
 *   presence only — at 1.18.161 "Kartu baru" / "Bekukan" trigger direct
 *   mutations (no modal/confirm by design), so they are deliberately
 *   not clicked here to avoid mutating the fixture card.
 * - Pockets reload consistency: asserts the data-settled empty-list
 *   branch ("Belum Ada Kantong") on both sides of a reload — the
 *   static main-wallet label alone (wallet-crud's reload assertion)
 *   passes even if the pockets query fails.
 *
 * NOTE: pages were under concurrent polish by another agent (committed,
 * not yet deployed) — re-harvest after their deploy if strings drift.
 */

test.describe('Card CRUD', () => {
  test('should display cards page headings and controls', async ({ authPage }) => {
    await authPage.goto('/cards');
    await waitForPageStable(authPage);

    await expect(authPage.getByRole('heading', { name: 'Kartu', level: 1 })).toBeVisible();
    await expect(authPage.getByRole('heading', { name: 'Kontrol kartu' })).toBeVisible();
    await expect(authPage.getByRole('heading', { name: 'Transaksi kartu' })).toBeVisible();
  });

  test('should display create-card button', async ({ authPage }) => {
    await authPage.goto('/cards');
    await waitForPageStable(authPage);

    await expect(authPage.getByRole('button', { name: 'Kartu baru' })).toBeVisible();
  });

  test('should display freeze toggle and limit control', async ({ authPage }) => {
    await authPage.goto('/cards');
    await waitForPageStable(authPage);

    // Freeze toggle label is state-dependent ("Bekukan" when active,
    // "Aktifkan" when frozen) — assert the control, not a click outcome.
    const freezeToggle = authPage
      .locator('button:has-text("Bekukan"), button:has-text("Aktifkan")')
      .first();
    await expect(freezeToggle).toBeVisible();
    await expect(authPage.getByRole('button', { name: 'Ubah Limit' })).toBeVisible();
  });
});

test.describe('Database Consistency Tests', () => {
  test('should keep pockets panel state after reload', async ({ authPage }) => {
    await authPage.goto('/pockets');
    await waitForPageStable(authPage);

    await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();
    // Data-settled branch signal: the empty-list state only renders
    // after the pockets query resolves (the main-wallet label above is
    // static and would pass even if the query failed).
    await expect(authPage.getByText('Belum Ada Kantong')).toBeVisible({ timeout: 10000 });

    await authPage.reload();
    await waitForPageStable(authPage);

    await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();
    await expect(authPage.getByText('Belum Ada Kantong')).toBeVisible({ timeout: 10000 });
  });
});
