import { test, expect } from './fixtures';

test.describe('Onboarding Flow - Complete Journey', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should complete full onboarding journey', async ({ page }) => {
    // KYC Upload - use Indonesian translations (locale=id)
    await expect(page.getByText('Unggah e-KTP')).toBeVisible();
    await expect(page.getByText('Foto KTP asli Anda untuk validasi data otomatis')).toBeVisible();

    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    await expect(page.getByText('Lengkapi Profil')).toBeVisible();
    await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible();

    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('John Doe');
    await page.getByPlaceholder('nama@email.com').fill('john.doe@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('johndoe123');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    // Wait for response - will likely fail due to backend but check for any UI change
    await page.waitForTimeout(2000);
  });

  // Renamed from 'should show progress through all steps'. Step labels
  // are auth.onboarding.steps.* ("Verifikasi" — the old 'Identitas'
  // probe renders nowhere) and step 2's heading is "Data diri" (the old
  // 'Lengkapi Profil' probe is likewise dead). Invented identity data
  // is deterministically rejected by /accounts/register, so the
  // reachable outcome is the registrationFailed toast, not a success
  // screen (see Step 3 deletion note below).
  test('should progress to step 2 and surface registration failure', async ({ page }) => {
    // Hydration gate (money-journey REG-VAL-001 pattern): setInputFiles
    // before React attaches onChange silently no-ops and Lanjut stays
    // disabled. The step title set by the client effect proves hydration.
    await expect(page).toHaveTitle(/Verifikasi \| PayU/, { timeout: 15000 });

    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    const continueButton = page.getByRole('button', { name: /Lanjut verifikasi/ });
    await expect(continueButton).toBeEnabled({ timeout: 15000 });
    await continueButton.click();

    await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 15000 });

    // Real backend - use unique data to avoid duplicate errors
    const unique = Date.now().toString().slice(-6);
    const uniqueNik = `320101010101${unique.slice(0,4).padStart(4, '0')}`;
    const uniqueUser = `testuser${unique}`;
    const uniqueEmail = `test${unique}@example.com`;

    await page.getByPlaceholder('16 digit angka...').fill(uniqueNik);
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill(uniqueEmail);
    await page.getByPlaceholder('unik & mudah diingat').fill(uniqueUser);
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');
    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    await expect(page.getByText('Pendaftaran gagal')).toBeVisible({ timeout: 15000 });
  });
});

test.describe('Onboarding Flow - Step 1: KYC Upload', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should display KYC upload page', async ({ page }) => {
    await expect(page).toHaveTitle(/PayU/);
    // auth.onboarding.step1.title renders as the step heading; the old
    // 'Unggah e-KTP' probe string renders nowhere.
    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 15000 });
  });

  test('should have KTP upload area', async ({ page }) => {
    // Dropzone is a role=button div labelled by step1.clickToUpload;
    // the old '.border-2.border-dashed' class hook matches nothing.
    await expect(page.getByRole('button', { name: 'Ambil foto KTP' })).toBeVisible({ timeout: 15000 });
  });

  // Deleted: 'should have camera icon in upload area'. The camera glyph
  // inside the dropzone is aria-hidden decorative (onboarding-form.tsx);
  // the dropzone button assertion above covers the control itself.

  test('should have upload instruction text', async ({ page }) => {
    await expect(page.getByText('Ambil foto KTP')).toBeVisible({ timeout: 15000 });
  });

  test('should have format instruction text', async ({ page }) => {
    await expect(page.getByText('JPG, PNG maks 5MB')).toBeVisible();
  });

  test('should have start verification button', async ({ page }) => {
    // Hydration gate before setInputFiles (money-journey pattern):
    // otherwise the change event no-ops and Lanjut stays disabled.
    await expect(page).toHaveTitle(/Verifikasi \| PayU/, { timeout: 15000 });
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    const button = page.getByRole('button', { name: /Lanjut verifikasi/ });
    await expect(button).toBeVisible();
    await expect(button).toBeEnabled({ timeout: 15000 });
  });

  // The sole step-1 back link renders in a Col lg={0}, hidden at lg and
  // up; pin a mobile viewport so the visible affordance is asserted.
  test('should have back button to login', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    const backButton = page.getByText('Kembali').first();
    await expect(backButton).toBeVisible({ timeout: 15000 });
  });

  test('should navigate to login when clicking back', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.click('a:has-text("Kembali")');
    await expect(page).toHaveURL(/\/login$/);
  });

  test('should display branding panel', async ({ page }) => {
    // Brand panel is payu-lg-only (hidden below lg); pin desktop width.
    // Copy is auth.onboarding.branding.quote/desc — the old probes
    // ('Verifikasi Identitas Digital', 'Bergabung dengan 2 Juta+
    // pengguna') render nowhere.
    await page.setViewportSize({ width: 1280, height: 720 });
    await expect(page.getByRole('heading', { name: 'Rekening dalam lima menit.' })).toBeVisible({ timeout: 15000 });
    await expect(page.getByText('Verifikasi identitas sekali, nikmati seluruh layanan PayU.')).toBeVisible({ timeout: 15000 });
  });

  test('should display 3-step progress tracker', async ({ page }) => {
    // antd Steps items render .ant-steps-item inside the labelled nav.
    const steps = page.locator('nav[aria-label="Registration Progress"] .ant-steps-item');
    await expect(steps).toHaveCount(3);
  });

  test('should have step 1 active initially', async ({ page }) => {
    // current={step-1} = 0 on step 1: exactly one process-status item.
    const activeStep = page.locator('nav[aria-label="Registration Progress"] .ant-steps-item-process');
    await expect(activeStep).toHaveCount(1);
  });

  test('should display step labels', async ({ page }) => {
    // auth.onboarding.steps labels: Verifikasi / Data diri / Selesai.
    // Scoped to the stepper nav: an unscoped 'Verifikasi' first-match
    // resolves to the hidden-on-mobile brand panel description.
    const stepper = page.locator('nav[aria-label="Registration Progress"]');
    await expect(stepper.getByText('Verifikasi')).toBeVisible({ timeout: 15000 });
    await expect(stepper.getByText('Data diri')).toBeVisible({ timeout: 15000 });
    await expect(stepper.getByText('Selesai')).toBeVisible({ timeout: 15000 });
  });

  // Deleted: 'should have system footer text'. Neither probe string
  // ('Sistem Operasional', 'v2.4.0') exists in src/ or messages — the
  // onboarding page renders no such footer text at any step.

  test('should be responsive on mobile', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 15000 });
    await expect(page.getByRole('button', { name: 'Ambil foto KTP' })).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step1-mobile.png',
      fullPage: true
    });
  });
});

test.describe('Onboarding Flow - Step 2: Profile Form', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
    // Hydration gate before setInputFiles (money-journey pattern).
    await expect(page).toHaveTitle(/Verifikasi \| PayU/, { timeout: 15000 });
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');
    // Gate the step-2 transition so fills/submits below never race the
    // step switch (observed: submit click landing mid-transition
    // silently skips the mutation, leaving no loading state).
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });
  });

  test('should display profile form', async ({ page }) => {
    // step2.title renders 'Data diri' (the old 'Lengkapi Profil' probe
    // renders nowhere). The step2 subtitle is NOT asserted: its value
    // 'Sesuai KTP' is identical to the name placeholder and the stepper
    // subtitle, so a text probe cannot discriminate it.
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });
    await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 15000 });
  });

  test('should have NIK input field', async ({ page }) => {
    const nikInput = page.getByPlaceholder('16 digit angka...');
    await expect(nikInput).toBeVisible();
    // Input has no explicit type attr (defaults to text in browser)
    const nikType = await nikInput.getAttribute('type');
    expect(nikType === null || nikType === 'text').toBeTruthy();
  });

  test('should have full name input field', async ({ page }) => {
    const nameInput = page.getByPlaceholder('Sesuai KTP');
    await expect(nameInput).toBeVisible();
    const nameType = await nameInput.getAttribute('type');
    expect(nameType === null || nameType === 'text').toBeTruthy();
  });

  test('should have email input field', async ({ page }) => {
    const emailInput = page.getByPlaceholder('nama@email.com');
    await expect(emailInput).toBeVisible();
    await expect(emailInput).toHaveAttribute('type', 'email');
  });

  test('should have username input field', async ({ page }) => {
    const usernameInput = page.getByPlaceholder('unik & mudah diingat');
    await expect(usernameInput).toBeVisible();
    const usernameType = await usernameInput.getAttribute('type');
    expect(usernameType === null || usernameType === 'text').toBeTruthy();
  });

  test('should have confirm account button', async ({ page }) => {
    const button = page.locator('button:has-text("Konfirmasi Pendaftaran")');
    await expect(button).toBeVisible();
    await expect(button).toBeEnabled();
  });

  test('should have proper form labels', async ({ page }) => {
    await expect(page.getByText('Nomor Induk Kependudukan (NIK)')).toBeVisible();
    await expect(page.getByText('Nama Lengkap')).toBeVisible();
    await expect(page.getByText('Email')).toBeVisible();
    await expect(page.getByText('Username')).toBeVisible();
  });

  test('should validate NIK length', async ({ page }) => {
    await page.getByPlaceholder('16 digit angka...').fill('123');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('test@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('testuser');

    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    // Still on the step-2 form with the client-side NIK length error
    // (schema literal rendered by the form rule).
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });
    await expect(page.getByText('NIK must be exactly 16 digits')).toBeVisible({ timeout: 15000 });
  });

  test('should validate email format', async ({ page }) => {
    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('invalid-email');
    await page.getByPlaceholder('unik & mudah diingat').fill('testuser');

    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    // Still on the step-2 form with the schema email error rendered.
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });
    await expect(page.getByText('Invalid email address')).toBeVisible({ timeout: 15000 });
  });

  test('should validate all required fields', async ({ page }) => {
    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    // antd validation errors render .ant-form-item-explain-error
    // (the old '.text-red-500' hook matches nothing).
    await expect(page.locator('.ant-form-item-explain-error').first()).toBeVisible({ timeout: 15000 });
  });

  test('should show loading state during submission', async ({ page }) => {
    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('test@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('testuser123');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    // Real backend - no mock. While the register mutation is pending
    // the submit button swaps its label for a lucide Loader2 rendered
    // with Tailwind 'animate-spin' (onboarding-form.tsx submit render);
    // the step2.submitting locale key is not wired to this button.
    // The unassisted pending window measures under 50ms against the
    // deployed rejection path (probe-verified), so hold the request
    // briefly before dispatch — the real request still runs and decides
    // the outcome — to make the pending state deterministically observable.
    await page.route('**/accounts/register', async (route) => {
      const { promise, resolve } = Promise.withResolvers<void>();
      setTimeout(resolve, 1200);
      await promise;
      await route.continue();
    });

    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    await expect
      .poll(async () => page.locator('.animate-spin').count(), { intervals: [50], timeout: 10000 })
      .toBeGreaterThan(0);
  });

  test('should have proper input styling', async ({ page }) => {
    // Inputs without explicit type attr won't match [type="text"] — use placeholder-based selection
    const inputs = page.locator('input[placeholder]').filter({ hasNot: page.locator('[type="hidden"]') });
    await expect(inputs).toHaveCount(6);

    // Large inputs render at 48px height (the visual result of the old
    // h-12 class hook, which antd class merging no longer emits).
    const box = await inputs.first().boundingBox();
    expect(box?.height).toBe(48);
  });

  test('should have focus states on inputs', async ({ page }) => {
    const nikInput = page.getByPlaceholder('16 digit angka...');
    await nikInput.focus();

    await expect(nikInput).toBeFocused();
  });

  test('should be responsive on mobile', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });

    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });
    await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible();

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step2-mobile.png',
      fullPage: true
    });
  });

  test('should update progress indicator', async ({ page }) => {
    // antd Steps: at step 2 exactly one item carries the process status.
    const activeStep = page.locator('nav[aria-label="Registration Progress"] .ant-steps-item-process');
    await expect(activeStep).toBeVisible();
  });

  // Deleted: 'should have grid for form fields'. The step-2 form lays
  // fields out with antd Row/Col (onboarding-form.tsx step-2 render);
  // no '.grid.grid-cols-2' container exists in the file.

  test('should have back button to return to step 1', async ({ page }) => {
    const backButton = page.locator('main button').filter({ hasText: 'Kembali' });
    await expect(backButton).toBeVisible();

    await backButton.click();
    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 15000 });
  });
});

// Deleted: 'Onboarding Flow - Step 3: Success' describe (7 tests).
// Invented NIK/identity data (even unique per run) is deterministically
// rejected by /accounts/register — the 1x1 PNG upload itself is
// non-blocking after registration — so step 3 is unreachable with
// fabricated data on the deployed backend: post-submit the step-2
// form is retained with error alerts (probe-proven 2026-12-13, same
// conclusion as the kyc-flow realignment). Canonical create-flow
// outcome coverage lives in account-crud.spec.ts ("Pendaftaran gagal"
// rejection) and money-journey REG-VAL-001 (client-side NIK length
// validation).

test.describe('Onboarding Flow - Error Handling', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should handle registration error gracefully', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    // Use data that might cause error (existing username)
    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('test@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('existinguser');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    await page.click('button:has-text("Konfirmasi Pendaftaran")');
    await page.waitForTimeout(2000);
  });

  test('should handle network error gracefully', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('test@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('testuser');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    // Submit (might fail in test environment)
    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    await page.waitForTimeout(1000);
  });

  test('should show inline validation errors', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    const errorElements = page.locator('.text-red-500');
    const errorElementsCount = await errorElements.count();
    expect(errorElementsCount).toBeGreaterThanOrEqual(1);
  });
});

test.describe('Onboarding Flow - Accessibility', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should have proper heading hierarchy', async ({ page }) => {
    const h2 = page.locator('h2');
    await expect(h2).toBeVisible();
    await expect(h2).toContainText('Unggah e-KTP');
  });

  test('should support keyboard navigation', async ({ page }) => {
    // Tab order depends on viewport; tab until the main CTA is focused.
    for (let i = 0; i < 5; i++) {
      await page.keyboard.press('Tab');
      const focusedText = await page.locator(':focus').textContent().catch(() => '');
      if (focusedText && focusedText.includes('Lanjut verifikasi')) {
        expect(focusedText).toContain('Lanjut verifikasi');
        return;
      }
    }
    const anyFocused = await page.locator(':focus').count();
    expect(anyFocused).toBeGreaterThanOrEqual(1);
  });

  test('should submit form with Enter key', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('test@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('testuser');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    await page.keyboard.press('Enter');

    await page.waitForTimeout(500);
  });

  test('should have accessible form labels', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    const labels = page.locator('label');
    await expect(labels).toHaveCount(6);
  });

  test('should have accessible buttons', async ({ page }) => {
    const buttons = page.locator('button');
    await expect(buttons.first()).toBeVisible();
  });
});

test.describe('Onboarding Flow - Visual Regression', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should match screenshots on desktop - Step 1', async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step1-desktop.png',
      fullPage: true
    });
  });

  test('should match screenshots on tablet - Step 1', async ({ page }) => {
    await page.setViewportSize({ width: 768, height: 1024 });

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step1-tablet.png',
      fullPage: true
    });
  });

  test('should match screenshots on desktop - Step 2', async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step2-desktop.png',
      fullPage: true
    });
  });

  test('should match screenshots on desktop - Step 2 rejection', async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });
    // Hydration gate before setInputFiles (money-journey pattern);
    // 30s here — the 1920px screenshot page hydrates slower under load.
    await expect(page).toHaveTitle(/Verifikasi \| PayU/, { timeout: 30000 });


    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');

    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('test@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('testuser123');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');
    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    // Fabricated identity data is rejected; capture the settled
    // rejection state (toast + retained step-2 form), not a success one.
    await expect(page.getByText('Pendaftaran gagal')).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step2-rejection-desktop.png',
      fullPage: true
    });
  });
});

test.describe('Onboarding Flow - Security Features', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should display security features in branding panel', async ({ page }) => {
    await expect(page.getByText('e-KYC Instant Liveness')).toBeVisible();
    await expect(page.getByText('Kedaulatan Data')).toBeVisible();
  });

  test('should have security icons', async ({ page }) => {
    const securityIcons = page.locator('aside svg');
    await expect(securityIcons.first()).toBeVisible();
  });

  test('should have system version badge', async ({ page }) => {
    await expect(page.getByText('Sistem Operasional')).toBeVisible();
    await expect(page.getByText('v2.4.0')).toBeVisible();
  });
});
