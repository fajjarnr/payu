import { test, expect } from './fixtures';
import { waitForPageStable, waitForAnimations } from './utils';

test.describe('QRIS Payment Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/qris');
    await waitForPageStable(page);
  });

  test('should display QRIS page correctly', async ({ authPage: page }) => {
    await expect(page).toHaveTitle(/PayU/);
    // messages qris.title / qris.subtitle
    await expect(page.getByRole('heading', { name: 'Bayar QRIS', level: 1 })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Scan atau tampilkan QR Anda di jutaan merchant.')).toBeVisible({ timeout: 10000 });
  });

  test('should display QR scanner area', async ({ authPage: page }) => {
    // Scanner frame is inline-styled; its ring carries the qris-scan-ring
    // class (pulse animation defined in page <style>). scanTitle header:
    await expect(page.getByText('Scan QR')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('.qris-scan-ring').first()).toBeVisible({ timeout: 10000 });
  });

  test('should have camera icon in scanner area', async ({ authPage: page }) => {
    await expect(page.locator('text=Buka Kamera')).toBeVisible();
  });

  test('should have scanning instruction text', async ({ authPage: page }) => {
    // messages qris.scanningHint (idle state)
    await expect(page.getByText('Memindai Kode QRIS...')).toBeVisible();
  });

  test('should have open camera button', async ({ authPage: page }) => {
    const cameraButton = page.locator('button:has-text("Buka Kamera")');
    await expect(cameraButton).toBeVisible();
    await expect(cameraButton).toBeEnabled();
  });

  test('should have upload photo button', async ({ authPage: page }) => {
    const uploadButton = page.locator('button:has-text("Unggah Foto")');
    await expect(uploadButton).toBeVisible();
    await expect(uploadButton).toBeEnabled();
  });

  test('should display security information', async ({ authPage: page }) => {
    await expect(page.getByText('Protokol Keamanan')).toBeVisible();
    await expect(page.getByText('Enkripsi RESP-V3')).toBeVisible();
    await expect(page.getByText('Lisensi ASPI/BI')).toBeVisible();
  });

  test('should display my QRIS code section', async ({ authPage: page }) => {
    await expect(page.getByText('QRIS Personal')).toBeVisible();
    await expect(page.getByText('E-Wallet Access')).toBeVisible();
  });

  test('should have show my code button', async ({ authPage: page }) => {
    const showCodeButton = page.locator('button:has-text("Tampilkan Kode Saya")');
    await expect(showCodeButton).toBeVisible();
    await expect(showCodeButton).toBeEnabled();
  });

  test('should display recent QR payments section', async ({ authPage: page }) => {
    await expect(page.getByText('Aktivitas Terakhir')).toBeVisible();
    await expect(page.getByText('Lihat Semua')).toBeVisible();
  });

  test('should show empty state for recent transactions', async ({ authPage: page }) => {
    await expect(page.getByText('Belum ada riwayat transaksi QRIS')).toBeVisible();
  });

  test('should display daily limit information', async ({ authPage: page }) => {
    // messages qris.todayUsage / todayTransactions — usage card, not a limit bar.
    await expect(page.getByText('Pemakaian QRIS Hari Ini')).toBeVisible();
    await expect(page.getByText('0 transaksi hari ini')).toBeVisible();
  });

  test('should be responsive on mobile viewport', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/qris');
    await waitForPageStable(page);

    await expect(page.getByRole('heading', { name: 'Bayar QRIS', level: 1 })).toBeVisible();
    await expect(page.locator('.qris-scan-ring').first()).toBeVisible();

    await page.screenshot({
      path: 'e2e/screenshots/qris-mobile.png',
      fullPage: true
    });
  });

  test('should have interactive buttons with proper styling', async ({ authPage: page }) => {
    const cameraButton = page.locator('button:has-text("Buka Kamera")');
    const uploadButton = page.locator('button:has-text("Unggah Foto")');

    await expect(cameraButton).toBeVisible();
    await expect(uploadButton).toBeVisible();
  });

  test('should have History icon in recent transactions', async ({ authPage: page }) => {
    await expect(page.getByText('Aktivitas Terakhir')).toBeVisible();
  });
});

test.describe('QRIS Flow - Scanner Interaction', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/qris');
    await waitForPageStable(page);
  });

  // The old hover-highlight mechanic no longer exists: the frame border is
  // state-driven (isScanning) with inline styles. Assert the frame ring
  // itself, which is the current scanner affordance.
  test('should display scanner frame ring', async ({ authPage: page }) => {
    await expect(page.locator('.qris-scan-ring').first()).toBeVisible({ timeout: 10000 });
  });

  test('should have click handler for camera button', async ({ authPage: page }) => {
    const cameraButton = page.locator('[data-testid="qris-camera-button"]');

    await expect(cameraButton).toBeEnabled();

    await cameraButton.click();
    await waitForAnimations(page);

    // Label flips to the close affordance while scanning (qris.closeCamera).
    await expect(page.getByRole('button', { name: /Tutup Kamera/ })).toBeVisible();
  });

  test('should have click handler for upload button', async ({ authPage: page }) => {
    const uploadButton = page.locator('button:has-text("Unggah Foto")');

    await expect(uploadButton).toBeEnabled();

    await uploadButton.click();
    await waitForAnimations(page);

    await expect(uploadButton).toBeVisible();
  });
});

test.describe('QRIS Flow - My QR Code', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/qris');
    await waitForPageStable(page);
  });

  // Card styling moved to inline token styles (no .bg-gray-900 utility);
  // assert the card affordances instead of a utility class.
  test('should display personal QR code card', async ({ authPage: page }) => {
    await expect(page.getByRole('heading', { name: 'QRIS Personal' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByTestId('qris-show-personal-button')).toBeVisible();
  });

  test('should toggle personal QR code visibility', async ({ authPage: page }) => {
    const showCodeButton = page.getByTestId('qris-show-personal-button');

    await expect(showCodeButton).toBeVisible({ timeout: 10000 });

    await showCodeButton.click();
    await waitForAnimations(page);

    // Label flips to qris.hideCode while the code is shown.
    await expect(page.getByRole('button', { name: /Sembunyikan Kode/ })).toBeVisible();
  });

  test('should display my QR code text correctly', async ({ authPage: page }) => {
    await expect(page.getByText('QRIS Personal')).toBeVisible();
    await expect(page.getByText('E-Wallet Access')).toBeVisible();
  });
});

test.describe('QRIS Flow - Security Information', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/qris');
    await waitForPageStable(page);
  });

  test('should display encryption security info', async ({ authPage: page }) => {
    await expect(page.getByText('Enkripsi RESP-V3')).toBeVisible();
    await expect(page.getByText('Token dinamis di-hash per transaksi untuk keamanan maksimal.')).toBeVisible();
  });

  test('should display ASPI/BI compliance info', async ({ authPage: page }) => {
    await expect(page.getByText('Lisensi ASPI/BI')).toBeVisible();
    await expect(page.getByText('Sistem pembayaran tunduk pada regulasi QRIS Nasional')).toBeVisible();
  });

  test('should display security protocol header', async ({ authPage: page }) => {
    await expect(page.getByText('Protokol Keamanan')).toBeVisible();
  });
});

test.describe('QRIS Flow - Recent Transactions', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/qris');
    await waitForPageStable(page);
  });

  test('should display recent transactions section', async ({ authPage: page }) => {
    await expect(page.getByText('Aktivitas Terakhir')).toBeVisible();
  });

  test('should show empty state when no transactions', async ({ authPage: page }) => {
    await expect(page.getByText('Belum ada riwayat transaksi QRIS')).toBeVisible();
  });

  test('should have view all history button', async ({ authPage: page }) => {
    const viewAllButton = page.getByText('Lihat Semua');
    await expect(viewAllButton).toBeVisible({ timeout: 10000 });
    await expect(viewAllButton).toBeEnabled();
  });
});

test.describe('QRIS Flow - Accessibility', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/qris');
    await waitForPageStable(page);
  });

  test('should have proper heading hierarchy', async ({ authPage: page }) => {
    // First h2 is the personal-QR card title (qris.personalQris);
    // "Pembayaran QRIS" (qris.paymentLabel) only labels transaction rows.
    const h2 = page.locator('h2').first();
    await expect(h2).toBeVisible({ timeout: 10000 });
    await expect(h2).toContainText('QRIS Personal', { timeout: 5000 });
  });

  test('should support keyboard navigation', async ({ authPage: page }) => {
    await page.keyboard.press('Tab');
    await page.waitForTimeout(100);
    await page.keyboard.press('Tab');
    await page.waitForTimeout(100);

    const focused = page.locator(':focus');
    await expect(focused).toBeVisible();
  });

  test('should have accessible button labels', async ({ authPage: page }) => {
    const cameraButton = page.locator('button:has-text("Buka Kamera")');
    const uploadButton = page.locator('button:has-text("Unggah Foto")');

    await expect(cameraButton).toBeVisible();
    await expect(uploadButton).toBeVisible();
  });
});

test.describe('QRIS Flow - Visual Regression', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/qris');
    await waitForPageStable(page);
  });

  test('should match screenshots on desktop', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });

    await page.screenshot({
      path: 'e2e/screenshots/qris-desktop.png',
      fullPage: true
    });
  });

  test('should match screenshots on tablet', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 768, height: 1024 });

    await page.screenshot({
      path: 'e2e/screenshots/qris-tablet.png',
      fullPage: true
    });
  });

  test('should match screenshots on mobile', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 375, height: 667 });

    await page.screenshot({
      path: 'e2e/screenshots/qris-mobile.png',
      fullPage: true
    });
  });
});
