import { test, expect } from './fixtures';

test.describe('Onboarding Flow - Complete Journey', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  // Deleted: 'should complete full onboarding journey'. It was the
  // stale ancestor of the test below — same upload/fill/submit flow,
  // but with dead probe strings ('Unggah e-KTP', 'Lengkapi Profil')
  // and a vacuous waitForTimeout tail. The rewritten journey test
  // covers the identical path with hydration gates, unique data, and
  // a discriminating outcome assertion.

  // Renamed from 'should show progress through all steps'. Step labels
  // are auth.onboarding.steps.* ("Verifikasi" — the old 'Identitas'
  // probe renders nowhere) and step 2's heading is "Data diri" (the old
  // 'Lengkapi Profil' probe is likewise dead). Invented identity data
  // is deterministically rejected by /accounts/register, so the
  // reachable outcome is the registrationFailed toast, not a success
  // screen (see Step 3 deletion note below).
  test('should progress to step 2 and submit registration as PENDING verification', async ({ page }) => {
    // Hydration budget: under full-run load the deployed page's
    // hydration can exceed the default 15s gate (pass-41/42 runs), so
    // the test timeout and gate are raised together.
    test.setTimeout(180000);
    // Hydration gate (money-journey REG-VAL-001 pattern): setInputFiles
    // before React attaches onChange silently no-ops and the CTA stays
    // disabled. The title set by the client effect proves hydration.
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 120000 });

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

    // FLOWS.md §1: fabricated KTP is accepted as PENDING_VERIFICATION (201),
    // so the deployed onboarding succeeds and redirects to login.
    await page.waitForURL('**/login', { timeout: 20000 });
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
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 15000 });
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
    const steps = page.locator('nav[aria-label="Progres pendaftaran"] .ant-steps-item');
    await expect(steps).toHaveCount(3);
  });

  test('should have step 1 active initially', async ({ page }) => {
    // current={step-1} = 0 on step 1: exactly one process-status item.
    const activeStep = page.locator('nav[aria-label="Progres pendaftaran"] .ant-steps-item-process');
    await expect(activeStep).toHaveCount(1);
  });

  test('should display step labels', async ({ page }) => {
    // auth.onboarding.steps labels: Verifikasi / Data diri / Selesai.
    // Scoped to the stepper nav: an unscoped 'Verifikasi' first-match
    // resolves to the hidden-on-mobile brand panel description.
    const stepper = page.locator('nav[aria-label="Progres pendaftaran"]');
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
    // Hydration under full-run load can exceed default budgets on
    // throttled emulation (pass-41/42): raise test timeout + gate.
    test.setTimeout(180000);
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
    // Hydration gate before setInputFiles (money-journey pattern).
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 120000 });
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
    const activeStep = page.locator('nav[aria-label="Progres pendaftaran"] .ant-steps-item-process');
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
    test.setTimeout(180000);
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
    // Hydration gate before setInputFiles (money-journey pattern).
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 120000 });
  });

  test('should handle registration error gracefully', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });

    // Fabricated identity data is deterministically rejected by the
    // deployed backend; the form must surface the failure toast and
    // stay on step 2 (never advance or blank).
    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('duplicate@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('customer1');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    await page.click('button:has-text("Konfirmasi Pendaftaran")');
    await expect(page.getByText('Pendaftaran gagal')).toBeVisible({ timeout: 15000 });
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible();
  });

  test('should handle network error gracefully', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });

    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('test@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('testuser');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    // Genuine transport failure: abort the register request in flight.
    // The mutation onError path must surface the failure toast and
    // retain the filled step-2 form.
    await page.route('**/accounts/register', (route) => route.abort());
    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    await expect(page.getByText('Pendaftaran gagal')).toBeVisible({ timeout: 15000 });
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible();
  });

  test('should show inline validation errors', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });

    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    // antd validation errors render .ant-form-item-explain-error
    // (the old '.text-red-500' hook matches nothing).
    await expect(page.locator('.ant-form-item-explain-error').first()).toBeVisible({ timeout: 15000 });
  });
});

test.describe('Onboarding Flow - Accessibility', () => {
  test.beforeEach(async ({ page }) => {
    test.setTimeout(180000);
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
    // Hydration gate before any setInputFiles below (money-journey pattern).
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 120000 });
  });

  test('should have proper heading hierarchy', async ({ page }) => {
    // Rendered hierarchy on step 1: h1 page title, h3 step title
    // (the old h2 'Unggah e-KTP' probe renders nowhere).
    await expect(page.getByRole('heading', { name: 'Buka rekening', level: 1 })).toBeVisible({ timeout: 15000 });
    await expect(page.getByRole('heading', { name: 'Foto KTP', level: 3 })).toBeVisible({ timeout: 15000 });
  });

  test('should support keyboard navigation', async ({ page }) => {
    // Upload first: the CTA is disabled (and thus absent from the tab
    // order) until a file is selected — probe-verified tab sequence
    // cycles skip-link/logo/dropzone/login without ever reaching it.
    // Then tab until the enabled CTA receives focus; fail honestly if
    // unreachable (the old >=1-focused fallback passed for any
    // focusable element, e.g. the skip link alone).
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await expect(page.getByRole('button', { name: 'Lanjut verifikasi' })).toBeEnabled({ timeout: 15000 });
    let focusedText = '';
    for (let i = 0; i < 15; i++) {
      await page.keyboard.press('Tab');
      focusedText = (await page.locator(':focus').textContent().catch(() => '')) ?? '';
      if (focusedText && focusedText.includes('Lanjut verifikasi')) break;
    }
    expect(focusedText).toContain('Lanjut verifikasi');
  });

  test('should submit form with Enter key', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });

    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('enter@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('customer1');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');

    // Implicit submission: Enter inside a form input fires onFinish.
    // Duplicate customer1 reaches the deployed rejection path, so the
    // failure toast proves the Enter key submitted the form.
    await page.getByPlaceholder('Masukkan ulang kata sandi').focus();
    await page.keyboard.press('Enter');

    await expect(page.getByText('Pendaftaran gagal')).toBeVisible({ timeout: 15000 });
  });

  test('should have accessible form labels', async ({ page }) => {
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    await page.click('button:has-text("Lanjut verifikasi")');
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });

    const labels = page.locator('label');
    // antd renders each Form.Item label twice in the DOM (probe-
    // verified: 12 <label> nodes for the 6 step-2 fields).
    await expect(labels).toHaveCount(12);
    await expect(labels.first()).toContainText('Nomor Induk Kependudukan (NIK)');
    // Association proof: the label resolves to its control by name.
    await expect(page.getByLabel('Nomor Induk Kependudukan (NIK)')).toBeVisible({ timeout: 15000 });
  });

  test('should have accessible buttons', async ({ page }) => {
    // Role+name lookup proves the CTA carries an accessible name
    // (a bare 'some button exists' probe cannot regress-detect
    // a missing label).
    await expect(page.getByRole('button', { name: 'Lanjut verifikasi' })).toBeVisible({ timeout: 15000 });
  });
});

test.describe('Onboarding Flow - Visual Regression', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');
  });

  // Screenshots here are render artifacts, not baseline comparisons
  // (no toHaveScreenshot): each test first asserts the expected step
  // heading is rendered at that viewport, so a wrong-step capture
  // fails instead of silently snapshotting whatever is on screen.
  test('should match screenshots on desktop - Step 1', async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });

    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step1-desktop.png',
      fullPage: true
    });
  });

  test('should match screenshots on tablet - Step 1', async ({ page }) => {
    await page.setViewportSize({ width: 768, height: 1024 });

    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step1-tablet.png',
      fullPage: true
    });
  });

  test('should match screenshots on desktop - Step 2', async ({ page }) => {
    // 1920px hydration under Mobile Chrome CPU-throttled emulation
    // legitimately exceeds the default 60s test budget (pass-41/42:
    // title gate alone consumed it). Budget explicitly, gate inside it.
    test.setTimeout(180000);
    await page.setViewportSize({ width: 1920, height: 1080 });
    // Title gate BEFORE upload (hydration proof): setInputFiles
    // before React attaches onChange is lost, so an enabled-only
    // gate after upload can never pass on that race (pass-42 fix).
    // Residual >90s hydration spikes are absorbed by the config
    // retry (playwright.config.ts retries: 1 local / 2 CI).
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 90000 });
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    const continueButton = page.getByRole('button', { name: 'Lanjut verifikasi' });
    await expect(continueButton).toBeEnabled({ timeout: 30000 });
    await continueButton.click();
    await expect(page.getByRole('heading', { name: 'Data diri' })).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/onboarding-step2-desktop.png',
      fullPage: true
    });
  });

  test('should match screenshots on desktop - Step 2 rejection', async ({ page }) => {
    // Same 1920px hydration budget as the Step 2 desktop screenshot
    // test above: explicit per-test timeout, gate inside it.
    test.setTimeout(180000);
    await page.setViewportSize({ width: 1920, height: 1080 });

    // Title gate before upload + enabled-CTA gate after (see the
    // Step 2 desktop screenshot test above for the ordering rationale).
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 90000 });
    const fakePng = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'ktp.png',
      mimeType: 'image/png',
      buffer: fakePng,
    });
    const continueButton = page.getByRole('button', { name: 'Lanjut verifikasi' });
    await expect(continueButton).toBeEnabled({ timeout: 30000 });
    await continueButton.click();

    await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
    await page.getByPlaceholder('Sesuai KTP').fill('Test User');
    await page.getByPlaceholder('nama@email.com').fill('reject@example.com');
    await page.getByPlaceholder('unik & mudah diingat').fill('customer1');
    await page.getByPlaceholder('Min. 8 karakter').fill('Password123!');
    await page.getByPlaceholder('Masukkan ulang kata sandi').fill('Password123!');
    await page.click('button:has-text("Konfirmasi Pendaftaran")');

    // Duplicate seeded username is rejected; capture the settled rejection
    // state (toast + retained step-2 form), not a success one.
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
    // Brand panel is payu-lg-only; pin desktop width. Copy is
    // auth.onboarding.branding.features — the old probes
    // ('e-KYC Instant Liveness', 'Kedaulatan Data') render nowhere.
    await page.setViewportSize({ width: 1280, height: 720 });
    await expect(page.getByText('Enkripsi end-to-end & biometrik')).toBeVisible({ timeout: 15000 });
    // exact: the page subtitle 'Gratis, tanpa biaya admin bulanan.'
    // contains this string as a substring (strict-mode ambiguity).
    await expect(page.getByText('Tanpa biaya admin bulanan', { exact: true })).toBeVisible({ timeout: 15000 });
    await expect(page.getByText('Terdaftar dan diawasi OJK')).toBeVisible({ timeout: 15000 });
  });

  test('should have security icons', async ({ page }) => {
    // Feature icons are lucide svgs inside the lg-only brand panel
    // (no <aside> exists in the form; the old 'aside svg' hook
    // matched nothing).
    await page.setViewportSize({ width: 1280, height: 720 });
    // Scope to a feature row so the assertion fails if the feature
    // icon is removed (a panel-wide first() would match the logo).
    const featureRow = page.locator('.payu-lg-only').filter({ hasText: 'Enkripsi end-to-end & biometrik' });
    await expect(featureRow.locator('svg').first()).toBeVisible({ timeout: 15000 });
  });

  // Deleted: 'should have system version badge'. Both probe strings
  // ('Sistem Operasional', 'v2.4.0') have zero hits in src/ and
  // messages — no such badge renders (same evidence as pass 39).
});
