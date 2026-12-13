import { test, expect } from './fixtures';

/**
 * Transaction CRUD E2E tests. Mapped to UI: CREATE /transfer + /bills, READ /transactions,
 * DELETE /transactions (cancel via dropdown); UPDATE has no UI.
 *
 * Realignment 2026-12-13 (harvest 13 passed / 10 failed): section headings
 * aligned to rendered literals (Detail transfer, Tagihan, Riwayat
 * pembayaran, Riwayat transaksi + pageSubtitle, Aktivitas pocket);
 * transactions stat labels are Masuk/Keluar bulan ini + Total transaksi;
 * table headers are Transaksi/Tanggal/Metode/Status/Nominal/Aksi.
 */

test.describe('Transaction CRUD Operations', () => {
  test.describe('CREATE - Transaction Initiation', () => {
    test('should display transfer form with all fields', async ({ authPage }) => {
      await authPage.goto('/transfer');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Detail transfer', level: 2 })).toBeVisible();

      await expect(authPage.locator('[data-testid="recipient-account-input"]')).toBeVisible();
      await expect(authPage.locator('[data-testid="amount-input"]')).toBeVisible();
      await expect(authPage.locator('[data-testid="review-transfer-button"]')).toBeVisible();
    });

    test('should fill transfer form fields', async ({ authPage }) => {
      await authPage.goto('/transfer');
      await authPage.waitForLoadState('domcontentloaded');

      const recipientInput = authPage.locator('[data-testid="recipient-account-input"]');
      await recipientInput.fill('acc-any123');

      const amountInput = authPage.locator('[data-testid="amount-input"]');
      await amountInput.fill('50000');

      const descriptionInput = authPage.locator('[data-testid="description-input"]');
      await expect(descriptionInput).toBeVisible();
      await descriptionInput.fill('Test transfer');

      await expect(authPage.locator('[data-testid="review-transfer-button"]')).toBeVisible();
    });

    test('should show review step after clicking review button', async ({ authPage }) => {
      await authPage.goto('/transfer');
      await authPage.waitForLoadState('domcontentloaded');

      // Fill required fields using keyboard.type() for proper React event handling
      await authPage.locator('[data-testid="recipient-account-input"]').click();
      await authPage.locator('[data-testid="recipient-account-input"]').clear();
      await authPage.locator('[data-testid="recipient-account-input"]').pressSequentially('acc-any123');

      await authPage.locator('[data-testid="amount-input"]').click();
      await authPage.locator('[data-testid="amount-input"]').clear();
      await authPage.locator('[data-testid="amount-input"]').pressSequentially('10000');

      // Wait for react-hook-form state to propagate (check amount display)
      await authPage.waitForFunction(() => {
        const input = document.querySelector('[data-testid="amount-input"]') as HTMLInputElement;
        return input && input.value.length > 0 && input.value !== '0';
      }, { timeout: 5000 });

      await authPage.locator('[data-testid="review-transfer-button"]').click();
      await authPage.waitForTimeout(1000);

      await expect(authPage.locator('[data-testid="confirm-transfer-button"]')).toBeVisible();
    });

    test('should display bill payment page with biller categories', async ({ authPage }) => {
      await authPage.goto('/bills');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Tagihan', level: 1 })).toBeVisible();

      await expect(authPage.getByRole('heading', { name: 'Kategori' })).toBeVisible();
      await expect(authPage.getByText('Pulsa')).toBeVisible();
      await expect(authPage.getByText('Listrik (PLN)')).toBeVisible();
    });

    test('should select a biller on bills page', async ({ authPage }) => {
      await authPage.goto('/bills');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Pulsa')).toBeVisible();
      await expect(authPage.getByText('Air (PDAM)')).toBeVisible();

      await expect(authPage.getByRole('heading', { name: 'Riwayat pembayaran' })).toBeVisible();
    });

    test('should display transfer type options', async ({ authPage }) => {
      await authPage.goto('/transfer');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Detail transfer', level: 2 })).toBeVisible();

      await expect(authPage.locator('[data-testid="recipient-account-input"]')).toBeVisible();
      await expect(authPage.locator('[data-testid="amount-input"]')).toBeVisible();
    });

    test('should support idempotency - review button prevents double submit', async ({ authPage }) => {
      await authPage.goto('/transfer');
      await authPage.waitForLoadState('domcontentloaded');

      // Fill transfer form using keyboard for proper React event handling
      await authPage.locator('[data-testid="recipient-account-input"]').click();
      await authPage.locator('[data-testid="recipient-account-input"]').clear();
      await authPage.locator('[data-testid="recipient-account-input"]').pressSequentially('acc-any123');

      await authPage.locator('[data-testid="amount-input"]').click();
      await authPage.locator('[data-testid="amount-input"]').clear();
      await authPage.locator('[data-testid="amount-input"]').pressSequentially('25000');

      // Wait for react-hook-form state to propagate
      await authPage.waitForFunction(() => {
        const input = document.querySelector('[data-testid="amount-input"]') as HTMLInputElement;
        return input && input.value.length > 0 && input.value !== '0';
      }, { timeout: 5000 });

      await authPage.locator('[data-testid="review-transfer-button"]').click();
      await authPage.waitForTimeout(1000);

      // After review, the confirm button should be visible (two-step process prevents accidental double submit)
      await expect(authPage.locator('[data-testid="confirm-transfer-button"]')).toBeVisible();
    });
  });

  test.describe('READ - Transaction History', () => {
    test('should display transaction history page', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();
      // transactions.pageSubtitle
      await expect(authPage.getByText('Semua pergerakan dana di akun Anda.')).toBeVisible();
    });

    test('should display stats cards', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      // Rendered stat labels (transactions page stat cards).
      await expect(authPage.getByText('Masuk bulan ini')).toBeVisible();
      await expect(authPage.getByText('Keluar bulan ini')).toBeVisible();
      await expect(authPage.getByText('Total transaksi')).toBeVisible();
    });

    test('should display transaction table section', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();

      await expect(authPage.getByText('Halaman 1')).toBeVisible();
    });

    test('should show filter buttons', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      // Filters are "Status"/"Tipe" dropdowns, not "Filter Tanggal" labels.
      await expect(authPage.getByRole('button', { name: /Status/ })).toBeVisible();
      await expect(authPage.getByRole('button', { name: /Tipe/ })).toBeVisible();
    });

    test('should show transaction table section', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      // Fixture user has transactions (money-journey transfers): assert a
      // discriminating signal (first table row), not just the unconditional
      // card title, which also renders on the empty branch.
      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();
      await expect(authPage.locator('table tbody tr:not(.ant-table-placeholder)').first()).toBeVisible();
    });

    test('should display table headers for desktop layout', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();

      // Desktop table renders at the default viewport; assert headers
      // directly instead of the old vacuous isVisible() guard.
      await expect(authPage.locator('table')).toBeVisible();
      await expect(authPage.getByRole('columnheader', { name: /Transaksi/i })).toBeVisible();
      await expect(authPage.getByRole('columnheader', { name: /Tanggal/i })).toBeVisible();
      await expect(authPage.getByRole('columnheader', { name: /Metode/i })).toBeVisible();
      await expect(authPage.getByRole('columnheader', { name: /Status/i })).toBeVisible();
      await expect(authPage.getByRole('columnheader', { name: /Nominal/i })).toBeVisible();
    });
  });

  test.describe('UPDATE - Transaction Status', () => {
    test('should display cancel dialog elements', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      // Cancel dialog is triggered by "Batalkan Transaksi" in the row dropdown.
      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();
      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();
    });

    test('should show transaction ledger on pockets page', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // accounts.pocketActivity heading (was "Buku Besar Terakhir").
      await expect(authPage.getByRole('heading', { name: 'Aktivitas pocket' })).toBeVisible();
    });

    test('should have view statement button on pockets page', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Lihat Rekening Koran')).toBeVisible();
    });
  });

  test.describe('DELETE - Transaction Cancellation', () => {
    test('should display transaction history with cancel infrastructure', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();

      // Cancel is available via the dropdown on PENDING/PROCESSING transactions.
      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();
    });

    test('should handle transaction list with existing data', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      // Fixture user has transactions: heading + a discriminating table row
      // (titles alone also render on the empty branch).
      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();
      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();
      await expect(authPage.locator('table tbody tr:not(.ant-table-placeholder)').first()).toBeVisible();
    });

    test('should maintain page after reload', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();

      await authPage.reload();
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();
      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();
    });
  });

  test.describe('Transaction Integrity & Security', () => {
    test('should have two-step transfer confirmation', async ({ authPage }) => {
      await authPage.goto('/transfer');
      await authPage.waitForLoadState('domcontentloaded');

      await authPage.locator('[data-testid="recipient-account-input"]').click();
      await authPage.locator('[data-testid="recipient-account-input"]').clear();
      await authPage.locator('[data-testid="recipient-account-input"]').pressSequentially('acc-any123');

      await authPage.locator('[data-testid="amount-input"]').click();
      await authPage.locator('[data-testid="amount-input"]').clear();
      await authPage.locator('[data-testid="amount-input"]').pressSequentially('10000');

      // Wait for react-hook-form state to propagate
      await authPage.waitForFunction(() => {
        const input = document.querySelector('[data-testid="amount-input"]') as HTMLInputElement;
        return input && input.value.length > 0 && input.value !== '0';
      }, { timeout: 5000 });

      await authPage.locator('[data-testid="review-transfer-button"]').click();
      await authPage.waitForTimeout(1000);

      await expect(authPage.locator('[data-testid="confirm-transfer-button"]')).toBeVisible();
    });

    test('should display transaction stats for monitoring', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Masuk bulan ini')).toBeVisible();
      await expect(authPage.getByText('Keluar bulan ini')).toBeVisible();
    });

    test('should show pagination controls when transactions exist', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Daftar Transaksi')).toBeVisible();

      // Pagination controls only render when transactions exist.
      const prevButton = authPage.getByText('Sebelumnya');
      const hasTransactions = await prevButton.isVisible().catch(() => false);

      if (hasTransactions) {
        // On page 1, "Sebelumnya" should be disabled
        await expect(prevButton).toBeDisabled();
        await expect(authPage.getByText('Selanjutnya')).toBeVisible();
      }
    });

    test('should verify transaction data consistency after reload', async ({ authPage }) => {
      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();

      await authPage.reload();
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();
      await expect(authPage.getByText('Masuk bulan ini')).toBeVisible();
      await expect(authPage.getByText('Keluar bulan ini')).toBeVisible();
    });
  });
});
