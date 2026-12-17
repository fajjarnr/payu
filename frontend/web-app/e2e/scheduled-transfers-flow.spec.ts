/**
 * E2E Tests: Scheduled Transfers (/scheduled-transfers)
 * Covers BUG-TEST-094
 *
 * Realignment 2026-12-13 (harvest 1 passed / 4 failed): rendered strings
 * come from the scheduledTransfers messages block — title "Transfer
 * terjadwal" (lowercase j), subtitle "Otomatiskan pembayaran rutin Anda.",
 * header action "Jadwal baru" (Link to /transfer), stat labels
 * Terjadwal bulan ini / Berhasil / Menunggu. The old Total Transfer /
 * Aktif / Dijeda / Selesai stat keys remain in messages but are not
 * rendered by the current stat cards.
 */
import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

test.describe('Scheduled Transfers Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/scheduled-transfers');
    await waitForPageStable(page);
  });

  test('should display scheduled transfers page with heading', async ({ authPage: page }) => {
    // scheduledTransfers.title (lowercase "jadwal") / subtitle
    await expect(page.getByRole('heading', { name: 'Transfer terjadwal', exact: true })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Otomatiskan pembayaran rutin Anda.')).toBeVisible();
  });

  test('should display stats cards', async ({ authPage: page }) => {
    // scheduledTransfers.statScheduledThisMonth / statSucceeded / statWaiting
    await expect(page.getByText('Terjadwal bulan ini')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Berhasil')).toBeVisible();
    await expect(page.getByText('Menunggu')).toBeVisible();
  });

  test('should display new transfer button', async ({ authPage: page }) => {
    // scheduledTransfers.newSchedule (header action, Button href -> link to /transfer)
    await expect(page.getByRole('link', { name: /Jadwal baru/ })).toBeVisible({ timeout: 10000 });
  });

  test('should show empty state when no scheduled transfers', async ({ authPage: page }) => {
    // Fixture user has no scheduled transfers: the active-schedule card
    // renders its heading + empty state deterministically (no conditional).
    await expect(page.getByRole('heading', { name: 'Jadwal aktif' })).toBeVisible();
    await expect(page.getByText('Belum ada transfer terjadwal')).toBeVisible();
    await expect(page.getByRole('link', { name: 'Buat Transfer Terjadwal' })).toBeVisible();
  });

  test('should navigate to transfer page on new transfer click', async ({ authPage: page }) => {
    await page.getByRole('link', { name: /Jadwal baru/ }).click();
    await expect(page).toHaveURL(/.*\/transfer/);
  });
});
