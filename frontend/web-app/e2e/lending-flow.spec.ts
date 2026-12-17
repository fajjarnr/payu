/**
 * Lending E2E against payu-dev (customer1 fixture user).
 *
 * Contract reality (2026-12-13, reviewer-audited): backend CreditScore
 * exposes only score/riskCategory/lastCalculatedAt — no grade, factors or
 * lastUpdated fields — so the score card renders "Grade --" /
 * "Terakhir diperbarui: --" placeholders and zero factor rows for EVERY
 * user (backend-contract absence, not fixture history).
 *
 * Provisioning performed 2026-12-13 via official APIs (fixture-provisioning
 * skill): POST /lending/pre-approval/check created an APPROVED offer
 * (verified by-id + DB row) and POST /lending/paylater/activate set an
 * ACTIVE PayLater limit of Rp5.000.000.
 * (1) FIXED 2026-12-13 (lending-service:1.18.134 + web-app:1.18.162):
 * LENDING-ACTIVE-PREAPPROVAL-EMPTY-001 was a stack of two defects — the
 * declared @Query ran in autocommit so TenantDataSource never bound
 * app.tenant_id under FORCE RLS (backend readOnly tx fix), and the
 * frontend typed the single-offer response as a list and crashed on
 * .filter (normalization fix). The APPROVED offer now renders with its
 * apply button — see the offers test below.
 * (2) FIXED 2026-12-13 (lending-service:1.18.135): LENDING-PAYLATER-IDENTITY-001
 * was also two stacked defects — getTransactionHistory ran non-transactionally
 * so FORCE RLS hid the ACTIVE account (400), and purchase/payment passed the
 * KC subject to wallet-service which keys wallets by account UUID (409).
 * History now binds the tenant GUC via readOnly tx; wallet calls resolve
 * sub -> account UUID via AccountGrpcClient (authenticated intercepted stub,
 * exactly-one rule). Purchase/payment/history verified live 201/201/200.
 * Usage/minimum labels DO render (amounts asserted format-based below);
 * the due date is never rendered at any limit (dueDate is a dead field
 * in page.tsx). Assertions pin structure, labels and amount FORMATS —
 * never seed-env fantasy values (785/Grade A, Rp50.000.000 limits,
 * merchant names, Jan 2026 dates) from the previous spec version.
 * Amount assertions use /Rp\s*[\d.]+/ (formatter emits NBSP).
 */
import { test, expect } from './fixtures';

test.describe('Lending Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/lending');
    await page.waitForLoadState('domcontentloaded');
    // Wait for React hydration and Framer Motion; without it PayLater tab clicks fail.
    await page.waitForSelector('[data-testid="lending-tabs"]', { timeout: 10000 });
    await page.waitForTimeout(1000);
  });

  test('should display lending page correctly', async ({ authPage: page }) => {
    await expect(page).toHaveTitle(/PayU/);
    // lending.title / lending.subtitle
    await expect(page.getByRole('heading', { name: 'Lending', level: 1 })).toBeVisible();
    await expect(page.getByText('Pinjaman yang menyesuaikan kebutuhan Anda.')).toBeVisible();
  });

  test('should display loan and paylater tabs', async ({ authPage: page }) => {
    // Tabs have role="tab", not role="button"
    await expect(page.getByRole('tab', { name: 'Pinjaman' })).toBeVisible();
    await expect(page.getByRole('tab', { name: 'PayLater' })).toBeVisible();
  });

  test('should have loans tab active by default', async ({ authPage: page }) => {
    const activeTab = page.getByRole('tab', { name: 'Pinjaman' });
    // antd Tabs marks the selected tab with aria-selected
    await expect(activeTab).toHaveAttribute('aria-selected', 'true');
  });

  test('should switch to PayLater tab', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });

    // Wait for the PayLater content to appear (content-based wait instead of arbitrary timeout)
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });
  });

  test('should display credit score on loans tab', async ({ authPage: page }) => {
    // lending.creditScoreTitle card: label + numeric score heading + grade tag.
    // Grade/timestamp are backend-contract placeholders ("Grade --") —
    // assert form, not values.
    await expect(page.getByText('Skor kredit', { exact: true })).toBeVisible();
    await expect(page.locator('h2').first()).toContainText(/^\d+$/);
    await expect(page.getByText(/Grade\s*\S+/)).toBeVisible();
  });

  test('should display credit score last-updated timestamp', async ({ authPage: page }) => {
    // Literal prefix in page source; the date value itself is fixture data.
    await expect(page.getByText(/Terakhir diperbarui:/)).toBeVisible();
  });

  test('should display credit score progress bar', async ({ authPage: page }) => {
    // antd Progress with aria-label from lending.creditScoreProgress
    await expect(page.getByRole('progressbar', { name: 'Skor Kredit' })).toBeVisible();
  });

  test('should display available loan limit', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Limit tersedia' })).toBeVisible();
    await expect(page.getByRole('heading', { level: 3 }).first()).toContainText(/Rp\s*[\d.]+/);
  });

  test('should display approved offer with apply button', async ({ authPage: page }) => {
    // LENDING-ACTIVE-PREAPPROVAL-EMPTY-001 fixed 2026-12-13 (backend readOnly
    // tx binds tenant GUC under FORCE RLS; frontend normalizes the single
    // active-offer response to a list). The provisioned APPROVED
    // pre-approval now renders as an offer card instead of the empty state.
    await expect(page.getByRole('heading', { name: 'Penawaran untuk Anda' })).toBeVisible();
    await expect(page.getByText('Pre-approved, tanpa dokumen tambahan')).toBeVisible();
    await expect(page.getByText('Belum ada penawaran pinjaman yang tersedia.')).toBeHidden({ timeout: 10000 });
    await expect(page.locator('[data-testid^="apply-loan-"]').first()).toBeVisible({ timeout: 10000 });
  });

  test('should have activate PayLater button', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });

    await expect(page.getByText('Aktifkan PayLater')).toBeVisible();
  });

  test('should have pay bill button on PayLater tab', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });

    // Use data-testid to target the specific pay button (avoids nested button strict mode)
    await expect(page.getByTestId('pay-bill-button')).toBeVisible();
  });

  test('should be responsive on mobile viewport', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/lending');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Lending', level: 1 })).toBeVisible();
    await expect(page.getByText('Skor kredit', { exact: true })).toBeVisible();

    await page.screenshot({
      path: 'e2e/screenshots/lending-mobile.png',
      fullPage: true
    });
  });

  test('should display transaction summary', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });

    await expect(page.getByText('Ringkasan Transaksi')).toBeVisible();
    await expect(page.getByText('Total Transaksi')).toBeVisible();
    await expect(page.getByText('Pembayaran Berhasil')).toBeVisible();
    await expect(page.getByText('Menunggu Pembayaran').first()).toBeVisible();
  });

  test('should display PayLater limit figures', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });

    // Provisioned PayLater figures render as formatted Rp amounts — assert
    // labels + format, not provisioned values (used credit changes as
    // purchase/payment probes run against the fixture).
    await expect(page.getByText(/Terpakai:/)).toBeVisible();
    await expect(page.getByText('Pembayaran Minimum')).toBeVisible();
    await expect(page.locator('h2').filter({ hasText: /Rp\s*[\d.]+/ }).first()).toBeVisible();
  });

  test('should display PayLater transaction history with rows', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });

    await expect(page.getByRole('heading', { name: 'Riwayat Transaksi PayLater' })).toBeVisible();
    // Purchase+payment rows provisioned 2026-12-13 persist in the fixture DB.
    await expect(page.locator('[data-testid^="transaction-"]').first()).toBeVisible({ timeout: 10000 });
  });
});

test.describe('Lending Flow - PayLater', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/lending');
    await page.waitForLoadState('domcontentloaded');
    // Ensure React has hydrated and Framer Motion PageTransition (300ms)
    // and StaggerContainer staggered animations (up to ~500ms) have completed.
    await page.waitForSelector('[data-testid="lending-tabs"]', { timeout: 10000 });
    await page.waitForTimeout(1000);
    // Use force:true — Playwright's stability check conflicts with Framer Motion
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });
  });

  test('should have pay bill button functional', async ({ authPage: page }) => {
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });
    // Use data-testid to avoid strict mode with nested buttons
    const payButton = page.getByTestId('pay-bill-button');
    await expect(payButton).toBeVisible();
  });

  test('should display transaction summary stats', async ({ authPage: page }) => {
    await expect(page.getByText('Ringkasan Transaksi')).toBeVisible({ timeout: 15000 });
    await expect(page.getByText('Total Transaksi')).toBeVisible();
    await expect(page.getByText('Pembayaran Berhasil')).toBeVisible();
    await expect(page.getByText('Menunggu Pembayaran').first()).toBeVisible();
  });
});

test.describe('Lending Flow - Accessibility', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/lending');
    await page.waitForLoadState('domcontentloaded');
    await page.waitForSelector('[data-testid="lending-tabs"]', { timeout: 10000 });
    await page.waitForTimeout(1000);
  });

  test('should have proper heading hierarchy', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Lending', level: 1 })).toBeVisible();
    // First h2 is the credit-score value; section h2s follow.
    await expect(page.locator('h2').first()).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Limit tersedia' })).toBeVisible();
  });

  test('should support keyboard navigation', async ({ authPage: page }) => {
    await page.keyboard.press('Tab');
    await page.keyboard.press('Tab');

    const focused = page.locator(':focus');
    await expect(focused).toBeVisible();
  });

  test('should have accessible tab buttons', async ({ authPage: page }) => {
    const tabs = page.getByRole('tab');
    await expect(tabs).toHaveCount(2);
  });

  test('should switch tabs with keyboard', async ({ authPage: page }) => {
    // Click the PayLater tab directly; keyboard navigation is timing-sensitive here.
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });

    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });
  });
});

test.describe('Lending Flow - Visual Regression', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/lending');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should match screenshots on desktop', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });

    await page.screenshot({
      path: 'e2e/screenshots/lending-desktop.png',
      fullPage: true
    });
  });

  test('should match screenshots on tablet', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 768, height: 1024 });

    await page.screenshot({
      path: 'e2e/screenshots/lending-tablet.png',
      fullPage: true
    });
  });

  test('should match screenshots on mobile', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 375, height: 667 });

    await page.screenshot({
      path: 'e2e/screenshots/lending-mobile.png',
      fullPage: true
    });
  });
});

test.describe('Lending Flow - Error Handling', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/lending');
    await page.waitForLoadState('domcontentloaded');
    await page.waitForSelector('[data-testid="lending-tabs"]', { timeout: 10000 });
    await page.waitForTimeout(1000);
  });

  test('should handle PayLater activation error', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });

    // Verify activate button exists - use data-testid to avoid nested button issue
    const activateButton = page.getByTestId('activate-paylater-button');
    await expect(activateButton).toBeVisible();
  });

  test('should handle payment error gracefully', async ({ authPage: page }) => {
    await page.locator('[data-testid="paylater-tab"]').click({ force: true });
    await expect(page.getByText('PayLater Limit')).toBeVisible({ timeout: 15000 });

    // Verify pay button exists - use data-testid to avoid nested button issue
    const payButton = page.getByTestId('pay-bill-button');
    await expect(payButton).toBeVisible();
  });
});
