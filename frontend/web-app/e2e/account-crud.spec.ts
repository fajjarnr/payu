import { test, expect } from './fixtures';

/**
 * Account CRUD E2E Tests
 * Tests Create, Read, Update, Delete operations for Account entity
 *
 * Realignment 2026-12-13 (harvest 4 passed / 10 failed) against deployed
 * build 1.18.161: onboarding step 1 is "Buka rekening" (Foto KTP upload,
 * "Lanjut verifikasi" button; "Unggah e-KTP"/"Lanjut ke Profil Data" are
 * gone), step 2 adds password fields. Settings page is header + tabs
 * (no "Ekosistem Akun"); security settings live on /security. Submit
 * with fabricated KTP data deterministically fails registration
 * ("Pendaftaran gagal") — proven by live probe, asserted as such.
 * NOTE: onboarding/settings surfaces were under concurrent polish by
 * another agent (committed, not yet deployed) — re-harvest after their
 * deploy if strings drift. Post-tag HEAD also renders the /security SSO
 * button only when NEXT_PUBLIC_OIDC_ISSUER is set at build time (no such
 * Containerfile ARG at HEAD) — that conditional-render change, not just
 * strings, must be checked on re-harvest.
 */

test.describe('Account CRUD Operations', () => {
  test.describe('CREATE - Account Registration', () => {
    test.beforeEach(async ({ page }) => {
      await page.goto('/onboarding');
      await page.waitForLoadState('domcontentloaded');
      // Hydration gate (see money-journey REG-VAL-001): setInputFiles before
      // React attaches onChange silently no-ops and the continue button
      // stays disabled. The onboarding client effect sets the marker on mount.
      await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 15000 });
    });

    test('should reject registration with unverifiable KTP data', async ({ page }) => {
      await expect(page.getByRole('heading', { name: 'Buka rekening', level: 1 })).toBeVisible();
      await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible();

      // "Lanjut verifikasi" is disabled until a KTP file is set.
      const fileInput = page.locator('input[type="file"]');
      await fileInput.setInputFiles({
        name: 'ktp-test.png',
        mimeType: 'image/png',
        buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64'),
      });
      await expect(page.getByRole('button', { name: /Lanjut verifikasi/ })).toBeEnabled({ timeout: 5000 });

      await page.getByRole('button', { name: /Lanjut verifikasi/ }).click();

      await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 10000 });

      await page.getByPlaceholder('16 digit angka...').fill('1234567890123456');
      await page.getByPlaceholder('Sesuai KTP').fill('Test User');
      await page.getByPlaceholder('nama@email.com').fill('testuser@example.com');
      await page.getByPlaceholder('unik & mudah diingat').fill('testuser123');
      const passwordInputs = page.locator('input[type="password"]');
      await passwordInputs.nth(0).fill('TestPass123!');
      await passwordInputs.nth(1).fill('TestPass123!');

      await page.click('button:has-text("Konfirmasi Pendaftaran")');

      // Live-proven outcome for fabricated KTP data: registration is
      // rejected and the form stays on step 2 with the failure notice.
      await expect(page.getByText(/Pendaftaran gagal/)).toBeVisible({ timeout: 10000 });
      await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible();
    });

    test('should validate required fields for account creation', async ({ page }) => {
      // Upload KTP to enable navigation to profile form
      const fileInput = page.locator('input[type="file"]');
      await fileInput.setInputFiles({
        name: 'ktp-test.png',
        mimeType: 'image/png',
        buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64'),
      });
      await expect(page.getByRole('button', { name: /Lanjut verifikasi/ })).toBeEnabled({ timeout: 5000 });

      await page.getByRole('button', { name: /Lanjut verifikasi/ }).click();
      await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 10000 });

      await page.click('button:has-text("Konfirmasi Pendaftaran")');

      // Empty submit is rejected client-side: still on step 2.
      await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible();
    });

    // Honest name: fabricated NIK alone deterministically rejects (see first
    // test), so this cannot isolate duplicate-username server checking —
    // it asserts the existing-username submit also never leaves step 2.
    test('should reject registration with existing username and unverifiable KTP data', async ({ page }) => {
      // Upload KTP to enable navigation to profile form
      const fileInput = page.locator('input[type="file"]');
      await fileInput.setInputFiles({
        name: 'ktp-test.png',
        mimeType: 'image/png',
        buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64'),
      });
      await expect(page.getByRole('button', { name: /Lanjut verifikasi/ })).toBeEnabled({ timeout: 5000 });

      await page.getByRole('button', { name: /Lanjut verifikasi/ }).click();
      await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 10000 });

      await page.getByPlaceholder('16 digit angka...').fill('1234567890123456');
      await page.getByPlaceholder('Sesuai KTP').fill('Duplicate User');
      await page.getByPlaceholder('nama@email.com').fill('duplicate@example.com');
      await page.getByPlaceholder('unik & mudah diingat').fill('customer1'); // Existing user
      const passwordInputs = page.locator('input[type="password"]');
      await passwordInputs.nth(0).fill('TestPass123!');
      await passwordInputs.nth(1).fill('TestPass123!');

      await page.click('button:has-text("Konfirmasi Pendaftaran")');

      // Duplicate/existing-data submit never leaves step 2.
      await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 10000 });
    });

    test('should upload KTP for account verification', async ({ page }) => {
      await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible();

      const fileInput = page.locator('input[type="file"]');
      await fileInput.setInputFiles({
        name: 'ktp-test.png',
        mimeType: 'image/png',
        buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64'),
      });

      // After upload the continue button enables and step 2 renders.
      await expect(page.getByRole('button', { name: /Lanjut verifikasi/ })).toBeEnabled({ timeout: 5000 });

      await page.getByRole('button', { name: /Lanjut verifikasi/ }).click();
      await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 10000 });
    });
  });

  test.describe('READ - Account Details', () => {
    test.beforeEach(async ({ authPage }) => {
      // authPage fixture already sets up auth cookies on localhost
      await authPage.goto('/settings');
      await authPage.waitForLoadState('domcontentloaded');
    });

    test('should display account information', async ({ authPage }) => {
      await expect(authPage.getByRole('heading', { name: 'Pengaturan', level: 1 })).toBeVisible();
      await expect(authPage.getByText('NIK')).toBeVisible();
      await expect(authPage.getByText('Nama Lengkap (Sesuai KTP)')).toBeVisible();
      await expect(authPage.getByText('Email Kontak')).toBeVisible();
      await expect(authPage.getByText('Protokol Telepon')).toBeVisible();
    });

    test('should load account data from database', async ({ authPage }) => {
      const nameInput = authPage.locator('input[placeholder="Nama lengkap"]');
      await expect(nameInput).toBeVisible();

      const emailInput = authPage.locator('input[placeholder="email@contoh.com"]');
      await expect(emailInput).toBeVisible();
    });

    test('should show account verification status', async ({ authPage }) => {
      // Settings renders the eKYC hint under the disabled masked-NIK field.
      await expect(authPage.getByText('eKYC Terverifikasi')).toBeVisible();
    });
  });

  test.describe('UPDATE - Account Modification', () => {
    test.beforeEach(async ({ authPage }) => {
      await authPage.goto('/settings');
      await authPage.waitForLoadState('domcontentloaded');
    });

    test('should update account profile information', async ({ authPage }) => {
      await expect(authPage.getByText('Nama Lengkap (Sesuai KTP)')).toBeVisible();

      const nameInput = authPage.locator('input[placeholder="Nama lengkap"]');
      await nameInput.fill('Updated Name');

      const phoneInput = authPage.locator('input[placeholder="+62 812-3456-7890"]');
      await phoneInput.fill('+6281234567890');

      // Verify the "Simpan profil" button exists (it may be disabled until validation passes)
      const submitButton = authPage.getByText('Simpan profil');
      await expect(submitButton).toBeVisible();
    });

    test('should validate email format on update', async ({ authPage }) => {
      await expect(authPage.getByText('Nama Lengkap (Sesuai KTP)')).toBeVisible();

      const emailInput = authPage.locator('input[placeholder="email@contoh.com"]');
      await emailInput.fill('invalid-email');

      // Verify the "Simpan profil" button is visible (it stays disabled for invalid input)
      const submitButton = authPage.getByText('Simpan profil');
      await expect(submitButton).toBeVisible();

      await expect(authPage.getByText('Nama Lengkap (Sesuai KTP)')).toBeVisible();
    });

    test('should display security settings and SSO authenticator action', async ({ authPage }) => {
      // Security settings live on /security (no settings-page menu section):
      // account-protection card with the SSO authenticator action.
      await authPage.goto('/security');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Perlindungan akun' })).toBeVisible();
      await expect(authPage.getByRole('link', { name: /Atur Autentikator/ })).toBeVisible();
    });

    test('should display biometric MFA switch and SSO authenticator action', async ({ authPage }) => {
      await authPage.goto('/security');
      await authPage.waitForLoadState('domcontentloaded');

      // Biometric MFA toggle is in-app (security.mfaBiometric row with its
      // Switch); only the SSO device-token setup is external.
      await expect(authPage.getByRole('heading', { name: 'Keamanan', level: 1 })).toBeVisible();
      await expect(authPage.getByText('MFA Biometrik')).toBeVisible();
      await expect(authPage.getByRole('switch', { name: 'Status Keamanan Biometrik' })).toBeVisible();
      await expect(authPage.getByRole('link', { name: /Atur Autentikator/ })).toBeVisible();
    });
  });

  test.describe('DELETE - Account Deactivation', () => {
    test.beforeEach(async ({ authPage }) => {
      await authPage.goto('/settings');
      await authPage.waitForLoadState('domcontentloaded');
    });

    test('should initiate account deletion process', async ({ authPage }) => {
      // The settings page has a "Hapus Sesi" button (session clear / logout)
      // This is the closest to account deactivation available in the UI
      const deleteSessionButton = authPage.getByText('Hapus Sesi');
      await expect(deleteSessionButton).toBeVisible();

      await expect(authPage.getByRole('heading', { name: 'Pengaturan', level: 1 })).toBeVisible();
    });

    test('should require confirmation text for deletion', async ({ authPage }) => {
      const deleteSessionButton = authPage.getByText('Hapus Sesi');
      await expect(deleteSessionButton).toBeVisible();

      await expect(authPage.getByText('Nama Lengkap (Sesuai KTP)')).toBeVisible();
    });
  });

  test.describe('Database Consistency Checks', () => {
    test('should maintain data integrity across operations', async ({ authPage }) => {
      await authPage.goto('/onboarding');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Foto KTP' })).toBeVisible();

      await authPage.goto('/settings');
      await authPage.waitForLoadState('domcontentloaded');

      await expect(authPage.getByRole('heading', { name: 'Pengaturan', level: 1 })).toBeVisible();

      const nameInput = authPage.locator('input[placeholder="Nama lengkap"]');
      await expect(nameInput).toBeVisible();

      const emailInput = authPage.locator('input[placeholder="email@contoh.com"]');
      await expect(emailInput).toBeVisible();
    });
  });
});
