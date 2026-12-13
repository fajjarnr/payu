/**
 * E2E Tests: Support / Help (/support)
 * Covers BUG-TEST-097
 *
 * Realignment 2026-12-13 (harvest 2 passed / 4 failed): the system-status
 * banner and infra-check button subjects do not exist — support.systemIntegrity
 * and support.viewHealth keys have zero render sites in src (dead keys,
 * verified repo-wide per L-746); the real header affordance is the
 * "Status layanan" button linking to /api/v1/health. FAQ items come from
 * the support-service API (English seeded questions render as collapsed
 * <details class="support-faq"> summaries), not the Indonesian i18n titles
 * the old spec polled with raced isVisible() calls. Phone channel is
 * deliberately absent (source comment: no backend/published number).
 */
import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

test.describe('Support Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/support');
    await waitForPageStable(page);
  });

  test('should display support page with heading', async ({ authPage: page }) => {
    // support.title / support.subtitle
    await expect(page.getByRole('heading', { name: 'Bantuan', exact: true })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Kami siap membantu, 24/7.')).toBeVisible();
  });

  test('should display system status action', async ({ authPage: page }) => {
    // support.systemStatus header action (links to the health endpoint);
    // the old banner/check-button subjects are dead keys (see header).
    // antd Button with href renders an anchor.
    await expect(page.getByRole('link', { name: 'Status layanan' })).toBeVisible({ timeout: 10000 });
  });

  test('should display support channels', async ({ authPage: page }) => {
    // support.liveChat / support.email quick cards render unconditionally;
    // phone has no backend in this deployment (source comment) — not asserted.
    await expect(page.getByText('Bantuan Langsung')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Protokol Email')).toBeVisible();
  });

  test('should display FAQ section', async ({ authPage: page }) => {
    // support.faqs heading + support.faqsSub
    await expect(page.getByRole('heading', { name: 'Pertanyaan umum' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Jawaban cepat untuk hal yang sering ditanyakan')).toBeVisible();
  });

  test('should display FAQ items from the support API', async ({ authPage: page }) => {
    // Items render as collapsed <details class="support-faq"> summaries fed
    // by SupportService.getFAQs(); assert the rendered list structurally
    // instead of pinning seeded question strings from the old seed env.
    // Branch asserted: load-OK with seeded FAQs present; the empty/error
    // branch renders support.noFaqs instead. Count threshold relaxed from
    // the old >=2 to >=1 deliberately — seed size is data, not contract.
    const items = page.locator('details.support-faq');
    await expect(items.first()).toBeVisible({ timeout: 10000 });
    await expect(items.first().locator('summary')).toBeVisible();
  });

  test('should display active tickets and message form', async ({ authPage: page }) => {
    // support.activeTickets heading + support.sendMessage form affordances.
    await expect(page.getByRole('heading', { name: 'Tiket aktif' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByRole('heading', { name: 'Kirim Pesan' })).toBeVisible();
    await expect(page.getByPlaceholder('Ringkas masalah Anda')).toBeVisible();
    await expect(page.getByPlaceholder('Ceritakan detailnya...')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Kirim' })).toBeVisible();
  });
});
