/**
 * E2E Tests: Backoffice Pages (/backoffice/*)
 * Covers BUG-TEST-099 through BUG-TEST-109 (11 backoffice pages)
 */
import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

// BUG-TEST-099: /backoffice dashboard (Command Center)
test.describe('Backoffice Dashboard', () => {
  test('should display command center heading', async ({ authPage: page }) => {
    await page.goto('/backoffice');
    await waitForPageStable(page);
    await expect(page.locator('main').getByRole('heading', { name: 'Command Center' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Pantau operasional PayU secara real-time.')).toBeVisible();
  });

  test('should display stat cards', async ({ authPage: page }) => {
    await page.goto('/backoffice');
    await waitForPageStable(page);
    await expect(page.locator('main').getByText('KYC tertunda')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Fraud terbuka')).toBeVisible();
    await expect(page.locator('main').getByText('Tiket terbuka')).toBeVisible();
    await expect(page.locator('main').getByText('Perlu perhatian')).toBeVisible();
  });

  test('should display quick link cards', async ({ authPage: page }) => {
    await page.goto('/backoffice');
    await waitForPageStable(page);
    await expect(page.locator('main').getByText('KYC Reviews')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Fraud Monitoring')).toBeVisible();
    await expect(page.locator('main').getByText('Customer Service')).toBeVisible();
    await expect(page.locator('main').getByText('CMS Content')).toBeVisible();
    await expect(page.locator('main').getByText('Compliance Audit')).toBeVisible();
    await expect(page.locator('main').getByText('Campaigns')).toBeVisible();
  });

  test('should navigate to KYC page from quick link', async ({ authPage: page }) => {
    await page.goto('/backoffice');
    await waitForPageStable(page);
    await page.locator('main').getByText('KYC Reviews').click();
    await expect(page).toHaveURL(/.*\/backoffice\/kyc/);
  });
});

// BUG-TEST-100: /backoffice/kyc
test.describe('Backoffice KYC Reviews', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/kyc');
    await waitForPageStable(page);
  });

  test('should display KYC reviews page', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'KYC Reviews' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Verifikasi identitas nasabah baru.')).toBeVisible();
  });

  test('should display search input', async ({ authPage: page }) => {
    await expect(page.getByPlaceholder('Cari nasabah atau nomor dokumen...')).toBeVisible({ timeout: 10000 });
  });

  test('should display table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'Nasabah' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Dokumen' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Status' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Aksi' })).toBeVisible();
  });

  test('should display empty or forbidden state for fixture user', async ({ authPage: page }) => {
    // Fixture user reaches a terminal empty/forbidden state, never rows.
    await expect(
      page.locator('main').getByText(/Tidak ada review ditemukan|Akses ditolak/),
    ).toBeVisible({ timeout: 10000 });
  });

  test('should display pagination controls', async ({ authPage: page }) => {
    await expect(page.locator('main').getByText('Sebelumnya')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Selanjutnya')).toBeVisible();
  });
});

// BUG-TEST-101: /backoffice/fraud
test.describe('Backoffice Fraud Monitoring', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/fraud');
    await waitForPageStable(page);
  });

  test('should display fraud monitoring page', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'Fraud Monitoring' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Deteksi dan tangani aktivitas mencurigakan.')).toBeVisible();
  });

  test('should display search and filters', async ({ authPage: page }) => {
    await expect(page.getByPlaceholder('Cari kasus...')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Semua Risiko')).toBeVisible();
    await expect(page.locator('main').getByText('Semua Status')).toBeVisible();
  });

  test('should display table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'Risiko' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Tipe Kecurangan' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Jumlah' })).toBeVisible();
  });

  test('should display empty or forbidden state for fixture user', async ({ authPage: page }) => {
    // Fixture user reaches a terminal empty/forbidden state, never rows.
    await expect(
      page.locator('main').getByText(/Tidak ada kasus ditemukan|Akses ditolak/),
    ).toBeVisible({ timeout: 10000 });
  });
});

// BUG-TEST-102: /backoffice/partners
test.describe('Backoffice Partner Management', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/partners');
    await waitForPageStable(page);
  });

  test('should display partners heading and new partner action', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'Partners' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('button', { name: /Mitra baru/ })).toBeVisible();
  });

  test('should display partner stat cards', async ({ authPage: page }) => {
    await expect(page.locator('main').getByText('Total mitra')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Mitra aktif')).toBeVisible();
    await expect(page.locator('main').getByText('Dalam review')).toBeVisible();
    await expect(page.locator('main').getByText('Volume SNAP BI')).toBeVisible();
  });

  test('should display search input', async ({ authPage: page }) => {
    await expect(page.getByPlaceholder('Cari mitra berdasarkan nama atau ID')).toBeVisible({ timeout: 10000 });
  });

  test('should display table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'Mitra' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Integrasi API' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Volume' })).toBeVisible();
  });
});

// BUG-TEST-103: /backoffice/customers
test.describe('Backoffice Customer Operations', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/customers');
    await waitForPageStable(page);
  });

  test('should display customer operations page', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'Customer Service' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Antrean tiket dan kepuasan nasabah.')).toBeVisible();
  });

  test('should display search input', async ({ authPage: page }) => {
    await expect(page.getByPlaceholder('Cari tiket atau ID nasabah...')).toBeVisible({ timeout: 10000 });
  });

  test('should display table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'No. Tiket' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Prioritas' })).toBeVisible();
  });

  test('should display data or loading state', async ({ authPage: page }) => {
    // Settlement poll over the three source-verified markers: row action
    // 'Buka' (customers table), shared loading label common.loading
    // ("Memuat..." — the old probe searched 'Memuat data...', which
    // renders nowhere), or table empty text 'Tidak ada tiket ditemukan'
    // (customers emptyText). Single-shot probes raced the fetch.
    await expect
      .poll(
        async () => {
          const hasData = await page.locator('main').getByText('Buka').first().isVisible().catch(() => false);
          const isLoading = await page.locator('main').getByText('Memuat...').isVisible().catch(() => false);
          const isEmpty = await page.locator('main').getByText('Tidak ada tiket ditemukan').isVisible().catch(() => false);
          return hasData || isLoading || isEmpty;
        },
        { timeout: 15000 },
      )
      .toBe(true);
  });
});

// BUG-TEST-104: /backoffice/compliance
test.describe('Backoffice Compliance / Audit Logs', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/compliance');
    await waitForPageStable(page);
  });

  test('should display compliance heading and export action', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'Compliance Audit' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('button', { name: /Ekspor/ })).toBeVisible();
  });

  test('should display compliance stat cards', async ({ authPage: page }) => {
    await expect(page.locator('main').getByText('Skor keamanan')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Log audit (24 jam)')).toBeVisible();
    await expect(page.locator('main').getByText('Akses gagal')).toBeVisible();
    await expect(page.locator('main').getByText('Status regulasi')).toBeVisible();
  });

  test('should display search input', async ({ authPage: page }) => {
    await expect(page.getByPlaceholder('Cari Transaction ID atau Merchant ID...')).toBeVisible({ timeout: 10000 });
  });

  test('should display audit table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'ID' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Aktivitas' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Risiko' })).toBeVisible();
  });
});

// BUG-TEST-105: /backoffice/cms
test.describe('Backoffice CMS Content', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/cms');
    await waitForPageStable(page);
  });

  test('should display CMS stat cards', async ({ authPage: page }) => {
    await expect(page.locator('main').getByText('Total konten')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Aktif sekarang')).toBeVisible();
    // Stat label is a <strong>; scheduled rows carry the same word as a Tag.
    await expect(page.locator('strong').filter({ hasText: /^Terjadwal$/ })).toBeVisible();
    await expect(page.locator('main').getByText('Menunggu review')).toBeVisible();
  });

  test('should display content type filter select', async ({ authPage: page }) => {
    await expect(page.getByRole('combobox', { name: 'Pilih tab konten' })).toBeVisible({ timeout: 10000 });
  });

  test('should display CMS heading and new content action', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'CMS Content' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByPlaceholder('Cari konten')).toBeVisible();
    // Two intentional entry points (toolbar + quick-editor empty state)
    // both open the create modal; assert the first is visible.
    await expect(page.getByRole('button', { name: /Konten baru/ }).first()).toBeVisible();
  });

  test('should display table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'Konten' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Jenis' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Prioritas' })).toBeVisible();
  });
});

// BUG-TEST-106: /backoffice/campaigns
test.describe('Backoffice Campaign Management', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/campaigns');
    await waitForPageStable(page);
  });

  test('should display campaigns heading and new campaign action', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'Campaigns' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('button', { name: /Kampanye baru/ })).toBeVisible();
  });

  test('should display campaign stat cards', async ({ authPage: page }) => {
    await expect(page.locator('main').getByText('Total kampanye')).toBeVisible({ timeout: 10000 });
    // Stat label is a <strong>; the same text also heads a table column.
    await expect(page.locator('strong').filter({ hasText: /^Reward terkirim$/ })).toBeVisible();
    await expect(page.locator('strong').filter({ hasText: /^Kampanye aktif$/ })).toBeVisible();
    await expect(page.locator('main').getByText('Kampanye draf')).toBeVisible();
  });

  test('should display search input', async ({ authPage: page }) => {
    await expect(page.getByPlaceholder('Cari kampanye')).toBeVisible({ timeout: 10000 });
  });

  test('should display table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'Kampanye' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Reward terkirim' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Nilai reward / kuota' })).toBeVisible();
  });
});

// BUG-TEST-107: /backoffice/broadcast — removed 2026-12-13: no such route
// exists in the current app (goto renders the 404 page); the section
// asserted a page that was never built. Re-add with the page if it ships.

// BUG-TEST-108: /backoffice/fx-rates
test.describe('Backoffice FX Rates Admin', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/backoffice/fx-rates');
    await waitForPageStable(page);
  });

  test('should display FX rates heading', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('heading', { name: 'FX Rates' })).toBeVisible({ timeout: 10000 });
  });

  test('should display FX rates stat cards', async ({ authPage: page }) => {
    await expect(page.locator('main').getByText('Pasangan aktif')).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByText('Penyedia sinkron')).toBeVisible();
    // Stat label is a <strong>; the subtitle also contains the phrase.
    await expect(page.locator('strong').filter({ hasText: /^Override manual$/ })).toBeVisible();
    await expect(page.locator('main').getByText('Status pasar')).toBeVisible();
  });

  test('should display search input', async ({ authPage: page }) => {
    await expect(page.getByPlaceholder('Cari pasangan mata uang')).toBeVisible({ timeout: 10000 });
  });

  test('should display table headers', async ({ authPage: page }) => {
    await expect(page.locator('main').getByRole('columnheader', { name: 'Mata uang' })).toBeVisible({ timeout: 10000 });
    await expect(page.locator('main').getByRole('columnheader', { name: 'Kurs' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Spread (%)' })).toBeVisible();
    await expect(page.locator('main').getByRole('columnheader', { name: 'Mode sinkron' })).toBeVisible();
  });
});

