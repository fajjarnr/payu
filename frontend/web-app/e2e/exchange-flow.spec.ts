/**
 * E2E Tests: Currency Exchange Flow (/exchange)
 * Covers BUG-TEST-091
 *
 * Realignment 2026-12-13 (harvest 0 passed / 8 failed): the page is
 * single-locale Indonesian — every assertion below uses the rendered
 * strings from messages/id.json (`exchange` block for page copy, `nav`
 * block for aria/help labels), verified against page.tsx source.
 */
import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

test.describe('Exchange Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/exchange');
    await waitForPageStable(page);
  });

  test('should display exchange page with heading and description', async ({ authPage: page }) => {
    // exchange.title / exchange.subtitle
    await expect(page.getByRole('heading', { name: 'Valuta asing', level: 1 })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Tukar mata uang dengan kurs transparan.')).toBeVisible();
  });

  test('should display exchange calculator section', async ({ authPage: page }) => {
    await expect(page.getByText('Anda kirim')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Anda terima')).toBeVisible();
    // nav.exchangeFromCurrencyAria / exchangeToCurrencyAria selects +
    // exchangeAmountAria spinbutton (label-only checks would pass with
    // the controls removed — restored per reviewer audit).
    await expect(page.locator('[aria-label="Dari mata uang"]')).toBeVisible();
    await expect(page.locator('[aria-label="Ke mata uang"]')).toBeVisible();
    await expect(page.getByRole('spinbutton', { name: 'Jumlah untuk ditukar' })).toBeVisible();
  });

  test('should display market status section', async ({ authPage: page }) => {
    // exchange.rateMovement / todayRate headings + supported-pairs label
    await expect(page.getByRole('heading', { name: 'Pergerakan USD/IDR' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Data pergerakan kurs belum tersedia.')).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Kurs hari ini' })).toBeVisible();
    // nav.exchangeMarketStatus / exchangeLastUpdate card (restored coverage).
    await expect(page.getByText('Status Pasar')).toBeVisible();
    await expect(page.getByText('Pembaruan Terakhir')).toBeVisible();
    await expect(page.getByText('Pasangan yang Didukung')).toBeVisible();
  });

  test('should display exchange CTA button', async ({ authPage: page }) => {
    // exchange.exchangeNow — disabled until an amount is entered.
    await expect(page.getByRole('button', { name: 'Tukar sekarang' })).toBeVisible({ timeout: 10000 });
  });

  test('should display recent exchanges section', async ({ authPage: page }) => {
    // Data-gated empty state: renders only when conversions load OK and are
    // empty (page.tsx history branch); load error shows exchangeHistoryError
    // instead. Fixture user currently has no exchanges — recheck fixture
    // state if this fails.
    await expect(page.getByRole('heading', { name: 'Tidak ada riwayat penukaran' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Penukaran yang Anda lakukan akan muncul di sini.')).toBeVisible();
  });

  test('should display exchange information panel', async ({ authPage: page }) => {
    // nav.exchangeRatesUpdated in the Info Box alert; exchange.rateHint
    // under the calculator's Konversi label; exchange.rateDisclaimer
    // under today's-rate card.
    await expect(page.getByText('Kurs ditukar diperbarui setiap 60 detik')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Kurs real-time')).toBeVisible();
    await expect(page.getByText('Kurs dapat berubah. Nilai final tampil di halaman konfirmasi.')).toBeVisible();
  });

  test('should have swap currencies button', async ({ authPage: page }) => {
    // nav.exchangeSwapCurrencies aria-label on the circle swap button.
    await expect(page.getByRole('button', { name: 'Tukar mata uang' })).toBeVisible({ timeout: 10000 });
  });

  test('should show help section', async ({ authPage: page }) => {
    // nav.needHelp heading + nav.contactSupport link to /support.
    await expect(page.getByRole('heading', { name: 'Butuh Bantuan?' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('link', { name: 'Hubungi dukungan' })).toBeVisible();
  });
});
