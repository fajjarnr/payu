/**
 * PayU E2E — login via Keycloak OIDC PKCE (real backend, no mocks).
 * Requires the dev cluster (payu-dev); the sole login test uses the
 * unauthenticated page fixture (no credentials needed) — credentials
 * never touch the web-app; /login only renders the sign-in button that
 * routes to the BFF authorize endpoint (LOGIN-003).
 *
 * The former second test here drove a full transfer with the fantasy
 * recipient "acc-bud456" behind layered catch-all fallbacks. It was
 * deleted 2026-12-13 (harvest 1 passed / 1 failed): the recipient is not
 * a saved beneficiary, so the review gate correctly stops at
 * "Penerima belum terverifikasi", and the canonical proven transfer
 * journey (provisioned beneficiary, exact debit, single-POST double
 * confirm) already lives in money-journey.spec.ts TRF-J-001..003.
 * Keeping a weaker duplicate with swallowed errors only masks drift.
 */
import { test, expect } from './fixtures';

test.describe('PayU E2E — login (real)', () => {
  test('login via payu-web-app — OIDC button renders', async ({ page }) => {
    await page.goto('/login');
    await expect(page.getByRole('button', { name: /Masuk|Sign in|Log in/i })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('button', { name: /Masuk|Sign in|Log in/i })).toBeEnabled();
  });
});
