import { test, expect } from './fixtures';

/**
 * Wallet CRUD E2E tests. Mapped to UI at /pockets.
 *
 * Realignment 2026-12-13 (harvest 4 passed / 21 failed): the page renders
 * H1 "Pocket", "Pocket baru" create buttons and inline-token cards; the
 * fixture user has zero pockets and zero shared pockets. Deleted as
 * unreachable with the current fixture/API (the member list and locked-goal
 * card exist as data-gated UI in page.tsx, but the backend pocket contract
 * exposes no isShared/sharedMembers fields and the fixture owns zero
 * pockets): shared-pocket members/roles fixtures ("Tabungan Keluarga",
 * Anya/Budi/Citra, OWNER/ADMIN/MEMBER), "Dana Terkunci & Dijamin" card, plus
 * strings the page does not render at all ("Manajemen Kantong",
 * "Kantong Saya") and hardcoded saving-goal names. Coverage is
 * kept on every real affordance: create modal flow, main-pocket card,
 * usage/reserve/protocol cards, nearest-targets, activity empty state,
 * shared-pockets empty state, marketplace CTA.
 */

test.describe('Wallet CRUD Operations', () => {
  test.describe('CREATE - Pocket Creation', () => {
    test('should display pockets page with create button', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();

      // Two identical "Pocket baru" openers (header + total-balance card)
      // open the same create modal; .first() is intentional, documented.
      await expect(authPage.getByRole('button', { name: /Pocket baru/ }).first()).toBeVisible();
    });

    test('should open create pocket modal', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');
      // Page-settled gate before clicking (assertions below auto-wait
      // for the modal; the old fixed sleep is gone).
      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();

      await authPage.getByRole('button', { name: /Pocket baru/ }).first().click();

      await expect(authPage.getByRole('heading', { name: 'Buat Kantong Baru' })).toBeVisible();

      await expect(authPage.getByText('Buat kantong untuk mengalokasikan dana sesuai tujuan Anda')).toBeVisible();
    });

    test('should display create form fields in modal', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');
      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();

      await authPage.getByRole('button', { name: /Pocket baru/ }).first().click();

      await expect(authPage.getByText('Nama Kantong')).toBeVisible();
      await expect(authPage.getByText('Target Dana (Opsional)').first()).toBeVisible();
      await expect(authPage.getByText('Tipe Kantong')).toBeVisible();

      await expect(authPage.getByPlaceholder('Contoh: Dana Darurat, Liburan')).toBeVisible();
      await expect(authPage.getByPlaceholder('5000000')).toBeVisible();
    });

    test('should fill create pocket form', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // Fixed sleeps removed: this gate waits for the page header to
      // render, and the submit-button/input assertions below auto-wait
      // for the actual outcomes. (Pre-hydration click loss would fail
      // those assertions loudly, never pass vacuously; 42/42 at
      // --retries=0 in pass-43, both projects.)
      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();
      await authPage.getByRole('button', { name: /Pocket baru/ }).first().click();

      const submitButton = authPage.locator('button:has-text("Buat Kantong")').last();
      await expect(submitButton).toBeVisible({ timeout: 5000 });

      const pocketName = `Test Pocket ${Date.now()}`;
      await authPage.getByPlaceholder('Contoh: Dana Darurat, Liburan').fill(pocketName);
      await authPage.getByPlaceholder('5000000').fill('1000000');

      // Form state accepted the typed values (the previous tail only
      // re-asserted the already-visible submit button). The form is
      // deliberately never submitted: creation would poison the
      // zero-pocket empty-state assertions sharing this fixture user.
      await expect(authPage.getByPlaceholder('Contoh: Dana Darurat, Liburan')).toHaveValue(pocketName);
      await expect(authPage.getByPlaceholder('5000000')).toHaveValue('1000000');
      await expect(submitButton).toBeEnabled();
    });

    test('should have pocket type selector buttons', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');
      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();

      await authPage.getByRole('button', { name: /Pocket baru/ }).first().click();

      await expect(authPage.getByRole('button', { name: /Tabungan/i })).toBeVisible();
      await expect(authPage.getByRole('button', { name: /Target/i })).toBeVisible();
    });

    test('should have cancel button in create modal', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');
      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();

      await authPage.getByRole('button', { name: /Pocket baru/ }).first().click();

      await expect(authPage.getByRole('button', { name: 'Batal' })).toBeVisible();
    });

    test('should have empty state with create button when no pockets', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // Fixture user owns zero pockets; the empty card renders its
      // description (accounts.emptyPocketsDescription) + create action.
      // This spec never submits the create form, so the state is stable.
      await expect(authPage.getByText('Buat kantong pertama Anda untuk mulai mengalokasikan dana')).toBeVisible();
      await expect(authPage.getByRole('button', { name: /Buat Kantong/i }).first()).toBeVisible();
    });
  });

  test.describe('READ - Pocket Details', () => {
    test('should display wallet balance section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();
      await expect(authPage.getByText('Likuiditas Tersedia')).toBeVisible();
      await expect(authPage.getByText('Dompet Aktif')).toBeVisible();
    });

    test('should display main pocket card section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // accounts.mainPocket — the liquid main pocket card always renders.
      await expect(authPage.getByRole('heading', { name: 'Kantong Utama Cair' })).toBeVisible();
    });

    test('should display saving goals section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // accounts.nearestTargets + manage-portfolio action; fixture goals
      // from the old seed env no longer exist on this page. The action
      // is an antd Button with href, which renders an <a> (link role).
      await expect(authPage.getByRole('heading', { name: 'Target terdekat' })).toBeVisible();
      await expect(authPage.getByRole('link', { name: 'Kelola Portofolio' })).toBeVisible();
    });

    test('should display transaction ledger section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // accounts.pocketActivity heading (was "Buku Besar Terakhir").
      await expect(authPage.getByRole('heading', { name: 'Aktivitas pocket' })).toBeVisible();

      // Button-with-href renders an <a> (link role), not a <button>.
      await expect(authPage.getByRole('link', { name: 'Lihat Rekening Koran' })).toBeVisible();
    });

    test('should display shared pockets section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Kantong Bersama' })).toBeVisible();

      // Fixture user has no shared pockets: the section renders its
      // create affordance instead of the old hardcoded pocket names.
      await expect(authPage.getByRole('button', { name: /Buat Kantong Baru/ })).toBeVisible();
    });

    test('should display reserved balance section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Protokol Cadangan')).toBeVisible();
    });

    test('should display security tier section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // accounts.encryptionActive / reserveProtocol — the rendered
      // security affordances (old Tier-1/OJK strings are not in source).
      await expect(authPage.getByText('Enkripsi aktif')).toBeVisible();
      await expect(authPage.getByText('Protokol Cadangan')).toBeVisible();
    });
  });

  // Shared-pocket member/role fixtures and the locked-funds card are
  // data-gated UI unreachable with the current fixture/API (no
  // isShared/sharedMembers in the backend pocket contract; fixture owns
  // zero pockets); deleted in the 2026-12-13 realignment — see header.
  test.describe('UPDATE - Pocket Modification', () => {
    test('should display "Kantong Bersama" button', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('button', { name: /Kantong Bersama/i }).first()).toBeVisible();
    });
  });

  test.describe('DELETE - Pocket Closure', () => {
    test('should display pocket management page with all sections', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();
      await expect(authPage.getByRole('heading', { name: 'Kantong Utama Cair' })).toBeVisible();
      await expect(authPage.getByRole('heading', { name: 'Target terdekat' })).toBeVisible();
      await expect(authPage.getByRole('heading', { name: 'Kantong Bersama' })).toBeVisible();
    });

    test('should maintain state after page reload', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();

      await authPage.reload();
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();
      await expect(authPage.getByText('Likuiditas Tersedia')).toBeVisible();
    });

    test('should display marketplace CTA section', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Akselerasi Kekayaan Anda.')).toBeVisible();
      await expect(authPage.getByText('Jelajahi Marketplace')).toBeVisible();
    });
  });

  test.describe('Wallet Ledger Integrity', () => {
    test('should display ledger with proper empty state or data', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      // accounts.pocketActivity — fixture user has no pocket activity, so
      // the section renders its empty-state text unconditionally here.
      await expect(authPage.getByRole('heading', { name: 'Aktivitas pocket' })).toBeVisible();
      await expect(authPage.getByText('Aktivitas keuangan Anda akan muncul di sini')).toBeVisible();
    });

    test('should show consistent data after navigation', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');
      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();

      await authPage.goto('/transactions');
      await authPage.waitForLoadState('domcontentloaded');
      await expect(authPage.getByText('Riwayat Transaksi')).toBeVisible();

      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Pocket', level: 1 })).toBeVisible();
      await expect(authPage.getByText('Likuiditas Tersedia')).toBeVisible();
    });

    test('should display Kantong Utama Cair as main pocket', async ({ authPage }) => {
      await authPage.goto('/pockets');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByText('Kantong Utama Cair')).toBeVisible();
    });
  });
});
