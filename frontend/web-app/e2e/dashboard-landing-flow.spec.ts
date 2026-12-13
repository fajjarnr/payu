/**
 * E2E Tests: Dashboard (/dashboard) and Landing Page (/)
 * Covers BUG-TEST-113 (dashboard functional tests) and BUG-TEST-115 (landing page)
 */
import { test, expect } from './fixtures';
import { test as publicTest, expect as publicExpect } from '@playwright/test';
import { waitForPageStable } from './utils';

// BUG-TEST-113: /dashboard — functional tests beyond basic render
test.describe('Dashboard Functional Tests', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/dashboard');
    await waitForPageStable(page);
  });

  test('should display main content area', async ({ authPage: page }) => {
    await expect(page.locator('#main-content')).toBeVisible({ timeout: 10000 });
  });

  test('should display loaded balance card', async ({ authPage: page }) => {
    // The dashboard renders a page-level Skeleton while useBalance loads
    // (dashboard/page.tsx); the loaded card renders
    // dashboard.primaryBalance ("Saldo utama", BalanceCard.tsx).
    // Auto-wait for that label instead of probing a styling class hook
    // plus a #main-content fallback that passed even if the card broke.
    await expect(page.getByText('Saldo utama', { exact: true })).toBeVisible({ timeout: 15000 });
  });

  // The dashboard home carries no investment CTA section by design
  // (dashboard/page.tsx comment + DashboardPage.test "keeps secondary
  // sections off home"); investments are reached via the layout nav.
  test('should expose investments in the dashboard navigation', async ({ authPage: page }) => {
    await expect(page.getByRole('link', { name: 'Investasi' })).toBeVisible();
  });

  test('should navigate to investments from the navigation', async ({ authPage: page }) => {
    const investLink = page.getByRole('link', { name: 'Investasi' });
    await expect(investLink).toBeVisible();
    await investLink.click();
    await expect(page).toHaveURL(/.*\/investments/);
  });

  test('should display lazy-loaded dashboard components', async ({ authPage: page }) => {
    await page.waitForTimeout(2000);
    const mainContent = page.locator('#main-content');
    const childCount = await mainContent.locator('> *').count();
    expect(childCount).toBeGreaterThanOrEqual(1);
  });

  test('should have skip link for accessibility', async ({ authPage: page }) => {
    const skipLink = page.locator('a[href="#main-content"]');
    await expect(skipLink).toBeAttached();
  });
});

// BUG-TEST-115: / landing page — functional tests
publicTest.describe('Landing Page Tests', () => {
  publicTest('should display landing page with hero section', async ({ page }) => {
    await page.goto('/');
    // Copy: messages/id.json -> landing.hero.title ("Solusi finansial")
    // + titleEm ("masa depan.") inside the single h1.
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expect(page.getByRole('heading', { level: 1 })).toContainText('Solusi finansial');
  });

  publicTest('should display navigation bar', async ({ page }) => {
    // Section links live in .payu-landing-links (display:none below 861px)
    // and CTAs in .payu-landing-ctas (below 640px) per the LandingNav style
    // block; pin desktop width rather than weakening the assertion for the
    // Mobile Chrome project. 'Tentang' from the old probe set is not a
    // landing nav label (landing.nav has no about key).
    await page.setViewportSize({ width: 1280, height: 720 });
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');
    await publicExpect(page.getByRole('link', { name: 'Fitur', exact: true })).toBeVisible({ timeout: 15000 });
    await publicExpect(page.getByRole('link', { name: 'Masuk', exact: true })).toBeVisible({ timeout: 15000 });
  });

  publicTest('should display CTA button to onboarding', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');
    // Hero CTA ("Buka rekening gratis", landing hero.cta in page.tsx) is
    // rendered at every viewport. The nav twin ("Buka rekening", no
    // "gratis") never matches this regex and is additionally hidden below
    // 640px. getByText('Buka Rekening') multi-matched hero+nav+bottom CTA,
    // threw strict-mode, and the catch made this test pass vacuously.
    const cta = page.getByRole('link', { name: /buka rekening gratis/i }).first();
    await publicExpect(cta).toBeVisible({ timeout: 15000 });
    await cta.click();
    await publicExpect(page).toHaveURL(/.*\/onboarding/);
  });

  publicTest('should display footer with copyright', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');
    // Source-verified string: landing footer.copyright rendered at
    // page.tsx footer line. The old search text ('2026 PayU Financial
    // Infrastructure') is a different namespace's string that never
    // renders here, and count >= 0 passed vacuously either way.
    await publicExpect(
      page.getByText('2026 PayU. Seluruh hak dilindungi.'),
    ).toBeVisible({ timeout: 15000 });
  });
});

// Deleted: 'should display card number in hero'. No card number renders on
// the landing page at any width: the hero's converter block is
// ConverterCard (page.tsx, below the CTA) and the only hardcoded
// card-number literal in source is the masked "4829 •••• •••• 1928" on
// the authenticated dashboard BalanceCard.
// The old fantasy number ('3243 4535 1345 6432') has no render site, so
// the test only ever passed via its hasPayU fallback.
