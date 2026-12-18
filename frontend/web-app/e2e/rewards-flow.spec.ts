/**
 * E2E Tests: Rewards & Gamification (/rewards)
 * Covers BUG-TEST-096
 *
 * Realignment 2026-12-13 (harvest 8 passed / 2 failed): H1/subtitle are
 * rewards.title/subtitle ("Hadiah" / "Poin dari setiap transaksi, untuk
 * hal yang Anda suka."). The joinedSuccessfully title also renders in the
 * referral-code stat card, so summary assertions scope to the Ringkasan
 * Referral card (all three row titles scoped uniformly).
 */
import { test, expect } from './fixtures';
import { waitForPageStable, waitForAnimations } from './utils';

test.describe('Rewards Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/rewards');
    await waitForPageStable(page);
  });

  test('should display rewards page with heading', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Hadiah', level: 1 })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Poin dari setiap transaksi, untuk hal yang Anda suka.')).toBeVisible();
  });

  test('should display three tabs', async ({ authPage: page }) => {
    await expect(page.getByRole('tab', { name: 'Poin Loyalty' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('tab', { name: 'Cashback' })).toBeVisible();
    await expect(page.getByRole('tab', { name: 'Referral' })).toBeVisible();
  });

  test('should display points tab content by default', async ({ authPage: page }) => {
    await expect(page.getByText('Saldo Poin')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Total Diperoleh')).toBeVisible();
    await expect(page.getByText('Total Ditukar')).toBeVisible();
  });

  test('should display earn points guide', async ({ authPage: page }) => {
    await expect(page.getByText('Cara Mendapatkan Poin')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Transaksi Rutin')).toBeVisible();
    await expect(page.getByText('Login Harian')).toBeVisible();
    await expect(page.getByText('Referral Teman')).toBeVisible();
    await expect(page.getByText('Event Khusus')).toBeVisible();
  });

  test('should display points history section', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Riwayat Poin' })).toBeVisible({ timeout: 10000 });
  });

  test('should switch to cashback tab', async ({ authPage: page }) => {
    await page.getByRole('tab', { name: 'Cashback' }).click();
    await waitForAnimations(page);
    await expect(page.getByText('Total Cashback')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Dikreditkan').first()).toBeVisible();
    await expect(page.getByText('Menunggu').first()).toBeVisible();
  });

  test('should display cashback history', async ({ authPage: page }) => {
    await page.getByRole('tab', { name: 'Cashback' }).click();
    await waitForAnimations(page);
    await expect(page.getByRole('heading', { name: 'Riwayat Cashback' })).toBeVisible({ timeout: 10000 });
  });

  test('should display active promotions in cashback tab', async ({ authPage: page }) => {
    await page.getByRole('tab', { name: 'Cashback' }).click();
    await waitForAnimations(page);
    await expect(page.getByText('Promosi Aktif')).toBeVisible({ timeout: 10000 });
  });

  test('should switch to referral tab', async ({ authPage: page }) => {
    await page.getByRole('tab', { name: 'Referral' }).click();
    await waitForAnimations(page);
    await expect(page.getByText('Kode Referral Anda')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Bagikan Link Referral')).toBeVisible();
  });

  test('should display referral summary', async ({ authPage: page }) => {
    await page.getByRole('tab', { name: 'Referral' }).click();
    await waitForAnimations(page);
    await expect(page.getByText('Ringkasan Referral')).toBeVisible({ timeout: 10000 });
    // Row titles (rewards.joinedSuccessfully/pendingTitle/earningsTitle):
    // joinedSuccessfully also renders in the referral-code stat card, so
    // scope to the Ringkasan Referral card (uniform for all three rows).
    const summaryCard = page.locator('.ant-card', {
      has: page.getByRole('heading', { name: 'Ringkasan Referral' }),
    });
    // exact: joinedDescription ("0 teman telah berhasil bergabung")
    // contains the Berhasil Bergabung title as a substring.
    await expect(summaryCard.getByText('Berhasil Bergabung', { exact: true })).toBeVisible();
    await expect(summaryCard.getByText('Menunggu Konfirmasi', { exact: true })).toBeVisible();
    await expect(summaryCard.getByText('Total Penghasilan', { exact: true })).toBeVisible();
  });
});
