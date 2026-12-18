import type { Page } from '@playwright/test';
import { test, expect } from './fixtures';

/**
 * Registration-flow specific branches (deployed build 1.18.161).
 *
 * Realignment 2026-12-13 (harvest 2 passed / 21 failed of 23). This file
 * was almost entirely a weaker duplicate of the canonical onboarding
 * coverage — account-crud.spec.ts CREATE block (realigned, probe-proven
 * fabricated-KTP submit outcome), money-journey.spec.ts REG-VAL-001
 * (exact "NIK must be exactly 16 digits" assertion), and kyc-flow.spec.ts
 * (stepper titles/state, branding panel, back affordances, upload
 * button + format hint, heading hierarchy, keyboard, per-field label
 * pairing). Deleted per weaker-duplicate taxonomy (skill
 * e2e-spec-realignment-harvest §5), each strictly weaker or vacuous:
 * - display page / back-to-home / progress tracker / step navigation /
 *   all-fields / form labels / KTP upload area / progress update /
 *   back-in-step-2 / heading hierarchy / keyboard: same steps asserted
 *   strictly stronger in the canonical specs named above (several also
 *   cascaded from the stale "Lanjut ke Profil Data" click — the deployed
 *   button is "Lanjut verifikasi" and disabled until a KTP is set).
 * - validate NIK length / validate required fields / require all
 *   fields: `.text-red-500` class probes; REG-VAL-001 asserts the exact
 *   zod message and account-crud asserts the empty-submit outcome.
 * - allow valid registration data: enabled-only check, strictly weaker
 *   than account-crud's full submit outcome.
 * - security badge: "Kedaulatan Data" is not rendered anywhere at the
 *   deployed tag (zero hits in src + messages) and the emerald-class
 *   count assertion was vacuous (`>= 0`).
 * - button styling: bg-primary class hook — styling assertion, no
 *   behavior; the antd primary button is covered by role assertions.
 * - loading state / success screen / Enter-key submit / email-format
 *   (original body): zero assertions after waits/clicks — vacuous.
 *   (No canonical pending-state assertion exists in the named specs;
 *   the identical spinner check remains in onboarding-flow.spec.ts —
 *   noted in kyc-flow.spec.ts header as well.)
 *
 * Kept here are the two validation branches no canonical spec isolates
 * (exact zod messages from src/types/index.ts: email, username) and the
 * mobile-panel-hidden branch:
 *
 * NOTE: onboarding surfaces were under concurrent polish by another
 * agent (committed, not yet deployed) — re-harvest after their deploy
 * if strings drift.
 */

const fakePng = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==',
  'base64',
);

// Canonical step-entry pattern (money-journey REG-VAL-001): gate on the
// step title set by the client effect before setInputFiles, or the
// upload silently no-ops and the continue button stays disabled.
async function goToStep2(page: Page) {
  await page.goto('/onboarding');
  await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 15000 });
  await page.locator('input[type="file"]').setInputFiles({
    name: 'ktp.png',
    mimeType: 'image/png',
    buffer: fakePng,
  });
  await page.getByRole('button', { name: /Lanjut verifikasi/ }).click();
  await expect(page.getByPlaceholder('16 digit angka...')).toBeVisible({ timeout: 10000 });
}

/** Fill step 2 with valid values except the caller-overridden fields. */
async function fillStep2(
  page: Page,
  overrides: { email?: string; username?: string } = {},
) {
  await page.getByPlaceholder('16 digit angka...').fill('3201010101010001');
  await page.getByPlaceholder('Sesuai KTP').fill('Test User');
  await page.getByPlaceholder('nama@email.com').fill(overrides.email ?? 'test@example.com');
  await page
    .getByPlaceholder('unik & mudah diingat')
    .fill(overrides.username ?? 'testuser123');
  const passwordInputs = page.locator('input[type="password"]');
  await passwordInputs.nth(0).fill('TestPass123!');
  await passwordInputs.nth(1).fill('TestPass123!');
}

test.describe('Registration Flow - Field Validation', () => {
  test('should validate email format', async ({ page }) => {
    await goToStep2(page);
    await fillStep2(page, { email: 'invalidemail' });

    await page.getByRole('button', { name: /Konfirmasi Pendaftaran/ }).click();

    // Exact zod message rendered under the field (src/types/index.ts).
    await expect(page.getByText('Invalid email address')).toBeVisible({ timeout: 10000 });
  });

  test('should validate username format', async ({ page }) => {
    await goToStep2(page);
    await fillStep2(page, { username: 'ab' }); // Below the 3-char minimum.

    await page.getByRole('button', { name: /Konfirmasi Pendaftaran/ }).click();

    await expect(page.getByText('Username must be at least 3 characters')).toBeVisible({ timeout: 10000 });
  });
});

test.describe('Registration Flow - Responsive', () => {
  test('should hide branding panel on mobile viewport', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/onboarding');
    await expect(page.locator('html[data-hydrated="onboarding"]')).toHaveCount(1, { timeout: 15000 });

    // Panel is lg-only (>=992px): hidden at mobile width, while the
    // step-1 upload heading remains visible.
    await expect(page.locator('[aria-label="Informasi PayU"]')).not.toBeVisible();
    await expect(page.getByRole('heading', { name: 'Foto KTP' })).toBeVisible({ timeout: 10000 });
  });
});
