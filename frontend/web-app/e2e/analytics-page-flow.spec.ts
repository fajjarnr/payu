/**
 * E2E Tests: Analytics / Financial Intelligence (/analytics)
 * Covers BUG-TEST-093
 */
import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

test.describe('Analytics Page Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/analytics');
    await waitForPageStable(page);
  });

  // Copy: messages/id.json -> analytics.title / analytics.subtitle
  test('should display analytics page with heading', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Analitik' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Pahami ke mana uang Anda pergi.')).toBeVisible();
  });

  // Stat card labels: analytics.totalExpenses/totalIncome/savingsRatio/
  // transactionsLabel (exact: 'Pengeluaran' alone is a substring of the
  // categories heading).
  test('should display income and expense stats', async ({ authPage: page }) => {
    await expect(page.getByText('Pengeluaran', { exact: true })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Pemasukan', { exact: true })).toBeVisible();
    await expect(page.getByText('Rasio tabungan', { exact: true })).toBeVisible();
    // 'Transaksi' also heads the merchant table column; the stat-card
    // label is the <strong> element.
    await expect(page.locator('strong').filter({ hasText: /^Transaksi$/ })).toBeVisible();
  });

  test('should display spending trajectory chart section', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Tren pengeluaran' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Rata-rata harian 30 hari terakhir')).toBeVisible();
  });

  test('should display chart legends', async ({ authPage: page }) => {
    await expect(page.getByText('Masuk', { exact: true })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Keluar', { exact: true })).toBeVisible();
  });

  test('should display spending breakdown section', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Kategori', exact: true })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Total Keluar')).toBeVisible();
  });

  test('should display connection status indicator', async ({ authPage: page }) => {
    const isLive = await page.getByText('Live Update').isVisible().catch(() => false);
    const isOffline = await page.getByText('Offline').isVisible().catch(() => false);
    expect(isLive || isOffline).toBeTruthy();
  });

  // The former AI savings-suggestion section is not rendered by the
  // current analytics page; the insight sentence is its successor.
  test('should display spending insight', async ({ authPage: page }) => {
    await expect(page.getByText(/dibanding periode sebelumnya/)).toBeVisible({ timeout: 10000 });
  });

  test('should display spending range selector', async ({ authPage: page }) => {
    await expect(page.getByText('30 hari', { exact: true })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Minggu', { exact: true })).toBeVisible();
  });
});
