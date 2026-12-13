/**
 * E2E Tests: Split Bill Flow (/split-bill)
 * Covers BUG-TEST-092
 *
 * Realignment 2026-12-13 (harvest 1 passed / 4 failed): title is
 * "Split bill" (lowercase b; exact matching is case-sensitive), subtitle
 * is splitBill.subtitle, and the create form is an always-visible inline
 * panel (showCreateModal initialises true) — there is no modal to open.
 * The "Terakhir" section renders emptyTitle when settled bills are empty
 * (data-gated branch in page.tsx).
 */
import { test, expect } from './fixtures';
import { waitForPageStable } from './utils';

test.describe('Split Bill Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/split-bill');
    await waitForPageStable(page);
  });

  test('should display split bill page with heading', async ({ authPage: page }) => {
    // splitBill.title (lowercase "bill") / splitBill.subtitle
    await expect(page.getByRole('heading', { name: 'Split bill', exact: true })).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Bagi tagihan tanpa hitung manual.')).toBeVisible();
  });

  test('should display stats cards', async ({ authPage: page }) => {
    // splitBill.statActive / statSettled / statTotal; the stat "Total" label
    // is a <strong> (summary panel has its own span "Total") — scope by tag.
    await expect(page.getByText('Aktif')).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Lunas')).toBeVisible();
    await expect(page.locator('strong:text-is("Total")')).toBeVisible();
  });

  test('should display new split bill button', async ({ authPage: page }) => {
    await expect(page.getByText('Split Bill Baru')).toBeVisible({ timeout: 10000 });
  });

  test('should show empty state in recent bills section', async ({ authPage: page }) => {
    // Data-gated: "Terakhir" card renders emptyTitle (secondary Text span)
    // when settled bills are empty — load errors coerce to [] upstream, so
    // the same branch renders. The same emptyTitle text also renders as a
    // <strong> in the global empty state; scope to the Terakhir card.
    await expect(page.getByRole('heading', { name: 'Terakhir' })).toBeVisible({ timeout: 10000 });
    await expect(
      page.locator('.ant-card', { has: page.getByRole('heading', { name: 'Terakhir' }) })
        .getByText('Belum ada Split Bill'),
    ).toBeVisible();
  });

  test('should display inline create panel with form fields', async ({ authPage: page }) => {
    // Create form is an inline panel shown by default (splitBill.createPanelTitle);
    // the header button only re-asserts the same open state.
    await expect(page.getByRole('heading', { name: 'Buat tagihan baru' })).toBeVisible({ timeout: 10000 });
    await expect(page.getByPlaceholder('Makan siang, nonton bareng...')).toBeVisible();
    await expect(page.getByPlaceholder('150000')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Buat', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Batal' })).toBeVisible();
  });
});
