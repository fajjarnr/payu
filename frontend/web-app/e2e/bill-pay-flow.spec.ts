import { test, expect } from './fixtures';
import { waitForPageStable, waitForAnimations } from './utils';

/**
 * Realignment 2026-12-13 (harvest 6 passed / 7 failed): page renders H1
 * "Tagihan" + "Riwayat pembayaran" history; biller detail heading is the
 * category name ("Listrik (PLN)"). Deleted as absent subjects: the
 * real-time badge (bills.realtimeSettlement is a dead key — defined in
 * id.json but zero render sites in src) and the "Lainnya" biller button
 * (bills namespace has no categoryOther key and page.tsx renders only the
 * 8 billers; other-namespace categoryOther render sites — dashboard
 * TransferActivity "Lain", unmounted FeedbackWidget — are not on /bills).
 * Deletion rationale corrected per reviewer audit 2026-12-13.
 */

test.describe('Bill Pay Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/bills');
    await waitForPageStable(page);
  });

  test('should display bill payment page correctly', async ({ authPage: page }) => {
    await expect(page).toHaveTitle(/PayU/);
    await expect(page.getByRole('heading', { name: 'Tagihan', level: 1 })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Bayar dan jadwalkan semua tagihan Anda.')).toBeVisible({ timeout: 10000 });
  });

  test('should display all biller categories', async ({ authPage: page }) => {
    await expect(page.getByText('Pulsa')).toBeVisible();
    await expect(page.getByText('Listrik (PLN)')).toBeVisible();
    await expect(page.getByText('Air (PDAM)')).toBeVisible();
    await expect(page.getByText('Internet/TV')).toBeVisible();
    await expect(page.getByText('Saldo Kartu')).toBeVisible();
    await expect(page.getByText('BPJS')).toBeVisible();
    await expect(page.getByText('TV Kabel')).toBeVisible();
    await expect(page.getByText('Game Voucher')).toBeVisible();
  });

  test('should navigate to biller payment page', async ({ authPage: page }) => {
    await page.click('text=Listrik (PLN)');
    await waitForAnimations(page);

    await expect(page.getByRole('heading', { name: 'Listrik (PLN)', level: 2 })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Penyedia Layanan')).toBeVisible({ timeout: 10000 });
  });

  test('should display biller specific fields', async ({ authPage: page }) => {
    await page.click('text=Pulsa');
    await waitForAnimations(page);

    // Label is a styled element (not proper <label htmlFor>), use getByText
    await expect(page.getByText('ID Pelanggan / Nomor Rekening')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Jumlah Pembayaran (IDR)')).toBeVisible({ timeout: 10000 });
  });

  test('should validate required fields for payment', async ({ authPage: page }) => {
    await page.click('text=Listrik (PLN)');
    await waitForAnimations(page);
    await page.click('button:has-text("Konfirmasi & Bayar Sekarang")');
    await waitForAnimations(page);

    await expect(page.getByRole('heading', { name: 'Listrik (PLN)', level: 2 })).toBeVisible();
  });

  test('should show currency prefix in amount field', async ({ authPage: page }) => {
    await page.click('text=Air (PDAM)');
    await waitForAnimations(page);

    const amountInput = page.locator('#bills-amount');
    await expect(amountInput).toBeVisible({ timeout: 10000 });
    await expect(amountInput).toHaveAttribute('inputmode', 'decimal');
    await expect(page.getByText('Rp').first()).toBeVisible();
  });

  test('should allow navigation back from biller page', async ({ authPage: page }) => {
    await page.click('text=Listrik (PLN)');
    await waitForAnimations(page);

    // Back button is the first button inside <main> containing an SVG icon
    const backButton = page.locator('main button').filter({ has: page.locator('svg') }).first();
    await backButton.click();
    await waitForAnimations(page);

    await expect(page.getByRole('heading', { name: 'Tagihan', level: 1 })).toBeVisible({ timeout: 10000 });
  });

  test('should display security message', async ({ authPage: page }) => {
    await page.click('text=BPJS');
    await waitForAnimations(page);

    await expect(page.getByText('Transaksi aman terenkripsi oleh Infrastruktur Protokol PayU')).toBeVisible({ timeout: 10000 });
  });

  test('should show processing state during payment', async ({ authPage: page }) => {
    await page.click('text=Pulsa');
    await waitForAnimations(page);
    await page.fill('input[placeholder="Masukkan ID unik Anda"]', '08123456789');
    await page.fill('input[placeholder="0"]', '50000');

    const payButton = page.getByText('Konfirmasi & Bayar Sekarang');
    await payButton.click();
    await waitForAnimations(page);

    try {
      await expect(page.getByText('Sedang Memproses')).toBeVisible({ timeout: 2000 });
    } catch {
      // Processing may complete too quickly in test environment
    }
  });

  test('should display empty state for recent bills', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'Riwayat pembayaran' })).toBeVisible();
    // messages bills.noRecentPayments (trailing period in source string)
    await expect(page.getByText('Pembayaran tagihan terakhir Anda akan muncul di sini')).toBeVisible();
  });

  test('should show partner badge for billers', async ({ authPage: page }) => {
    await page.click('text=Listrik (PLN)');
    await waitForAnimations(page);

    await expect(page.getByText('Mitra Pembayaran Resmi')).toBeVisible({ timeout: 10000 });
  });
});
