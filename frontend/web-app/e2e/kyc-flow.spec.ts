import type { Page } from '@playwright/test';
import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

/**
 * KYC onboarding surface tests (deployed build 1.18.161).
 *
 * Realignment 2026-12-13 (harvest 5 passed / 19 failed). Kept tests cover
 * affordances the canonical create-flow specs do not assert: branding
 * panel copy, stepper titles/state (antd Steps in
 * nav[aria-label="Registration Progress"]), back affordances (PayU link
 * to home, step-2 "Kembali" button), upload control + format hint,
 * heading hierarchy, keyboard focus, step-2 per-field label pairing.
 *
 * Deleted as weaker duplicates / vacuous (skill e2e-spec-realignment-harvest
 * §5) — canonical coverage: account-crud.spec.ts CREATE block (realigned,
 * probe-proven "Pendaftaran gagal" submit outcome, hydration title gate)
 * and money-journey.spec.ts REG-VAL-001 (NIK-specific validation error):
 * - validate NIK format, require NIK, require all fields, show success
 *   after valid submission (catch-all): same steps asserted strictly
 *   stronger canonically (auto-waiting placeholder/screen assertions,
 *   exact failure outcome); fabricated KTP data deterministically
 *   cannot succeed (probe-proven), so success-state assertions are
 *   unreachable. (The step navigation flow itself is retained below in
 *   realigned stepper-state form.)
 * - loading state on submit: no pending-state assertion exists in the
 *   canonical specs above; the identical spinner check remains in
 *   onboarding-flow.spec.ts and is not strictly stronger.
 * - Success State describe (settlement OR-poll / loading spinner):
 *   weaker than account-crud's specific settled branch, plus
 *   try/catch + expect(true) branches.
 * - Visual Regression screenshots (3): zero assertions, screenshot-only.
 * - Camera upload area class locator (.border-dashed): stale styling
 *   hook — replaced by the upload button role in the kept test below.
 *
 * NOTE: onboarding surfaces were under concurrent polish by another
 * agent (committed, not yet deployed) — re-harvest after their deploy
 * if strings drift.
 */

const fakePng = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==',
  'base64',
);

// Hydration gate (see money-journey REG-VAL-001): setInputFiles before
// React attaches onChange silently no-ops and the continue button
// stays disabled. The document title is set by the client step effect.
async function uploadKtpAndContinue(page: Page) {
  await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 15000 });
  await page.locator('input[type="file"]').setInputFiles({
    name: 'ktp.png',
    mimeType: 'image/png',
    buffer: fakePng,
  });
  await page.getByRole('button', { name: /Lanjut verifikasi/ }).click();
  await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 10000 });
}

test.describe('KYC Onboarding Flow', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await waitForPageStable(page);
  });

  test('should display KYC verification page correctly', async ({ page }) => {
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 15000 });
    // Deployed step 1 (messages id.json auth.onboarding): H1 + Foto KTP card.
    await expect(page.getByRole('heading', { name: 'Buka rekening', level: 1 })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 10000 });
  });

  test('should have branding panel on the left', async ({ page }) => {
    // Branding panel only renders at lg widths (>=992px) — pin desktop
    // viewport so the Mobile Chrome project does not hide it.
    await page.setViewportSize({ width: 1920, height: 1080 });
    // Deployed branding copy (auth.onboarding.branding: quote + features),
    // scoped to the panel (feature texts also occur in form copy).
    // ("PayU Banking for your next chapter" is not a single rendered text
    // node at the tag — brand name and tagline live in separate spans.)
    const panel = page.locator('[aria-label="Branding"]');
    await expect(panel.getByRole('heading', { name: 'Rekening dalam lima menit.', level: 2 })).toBeVisible();
    await expect(panel.getByText('Enkripsi end-to-end & biometrik')).toBeVisible();
    await expect(panel.getByText('Tanpa biaya admin bulanan')).toBeVisible();
  });

  test('should navigate back to home page', async ({ page }) => {
    // The PayU home link lives in the lg-only branding panel (>=992px) —
    // pin a desktop viewport so Mobile Chrome does not hide it.
    await page.setViewportSize({ width: 1920, height: 1080 });
    // Deployed back affordance: branding PayU link (href="/", aria-label PayU).
    const homeLink = page.getByRole('link', { name: 'PayU' });
    await expect(homeLink).toBeVisible({ timeout: 10000 });

    await homeLink.click();
    await expect(page).toHaveURL(/\/id\/?$/);
  });

  test('should display step progress indicators', async ({ page }) => {
    // antd Steps titles inside the labelled nav (steps.identity/profile/complete).
    const stepperNav = page.locator('nav[aria-label="Registration Progress"]');
    await expect(stepperNav.getByText('Verifikasi', { exact: true })).toBeVisible();
    await expect(stepperNav.getByText('Data diri', { exact: true })).toBeVisible();
    await expect(stepperNav.getByText('Selesai', { exact: true })).toBeVisible();
  });

  test('should have first step active initially', async ({ page }) => {
    const stepperNav = page.locator('nav[aria-label="Registration Progress"]');
    await expect(stepperNav.locator('.ant-steps-item-process')).toHaveCount(1);
  });

  test('should display camera upload area', async ({ page }) => {
    await expect(page.getByRole('button', { name: /Ambil foto KTP/ })).toBeVisible({ timeout: 10000 });
  });

  test('should have format instruction text', async ({ page }) => {
    await expect(page.getByText('JPG, PNG maks 5MB')).toBeVisible();
  });
});

test.describe('KYC Flow - Step Navigation', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await waitForPageStable(page);
  });

  test('should move from step 1 to step 2', async ({ page }) => {
    await uploadKtpAndContinue(page);

    // Stepper state transition: step 1 finished, step 2 processing.
    const stepperNav = page.locator('nav[aria-label="Registration Progress"]');
    await expect(stepperNav.locator('.ant-steps-item-finish')).toHaveCount(1);
    await expect(stepperNav.locator('.ant-steps-item-process')).toHaveCount(1);
  });

  test('should move back from step 2 to step 1', async ({ page }) => {
    await uploadKtpAndContinue(page);

    // Step-2 back button (step2.backButton = "Kembali"), scoped to main form.
    await page.locator('main button').filter({ hasText: 'Kembali' }).click();

    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 10000 });
  });
});

test.describe('KYC Flow - Accessibility', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/onboarding');
    await waitForPageStable(page);
  });

  test('should have proper heading hierarchy', async ({ page }) => {
    // The step-1 h2 is the branding quote in the lg-only panel (>=992px) —
    // pin a desktop viewport so Mobile Chrome does not hide it.
    await page.setViewportSize({ width: 1920, height: 1080 });
    await expect(page.getByRole('heading', { name: 'Buka rekening', level: 1 })).toBeVisible({ timeout: 10000 });
    const h2 = page.locator('h2').first();
    await expect(h2).toBeVisible({ timeout: 10000 });
    await expect(h2).toContainText('Rekening dalam lima menit.', { timeout: 5000 });
  });

  test('should support keyboard navigation', async ({ page }) => {
    // First Tab stop may be the visually-hidden skip link (exempt);
    // from the second stop a visible focus is required.
    await page.keyboard.press('Tab');
    await page.keyboard.press('Tab');
    const focused = page.locator(':focus');
    await expect(focused).toBeVisible();
  });

  test('should have accessible form labels', async ({ page }) => {
    await uploadKtpAndContinue(page);

    // Every step-2 field (NIK, fullname, email, username, password,
    // confirm-password) has an htmlFor label paired with its control.
    // (A raw label count is not discriminating: both steps' labels can
    // coexist in the DOM.)
    for (const id of [
      'onboarding-nik',
      'onboarding-fullname',
      'onboarding-email',
      'onboarding-username',
      'onboarding-password',
      'onboarding-confirm-password',
    ]) {
      await expect(page.locator(`label[for="${id}"]`)).toBeVisible();
      await expect(page.locator(`#${id}`)).toBeVisible();
    }
  });
});
