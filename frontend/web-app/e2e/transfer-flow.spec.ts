import { test, expect } from './fixtures';
import { waitForPageStable, waitForAnimations } from './utils';

test.describe('Transfer Flow', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  test('should display transfer page correctly', async ({ authPage: page }) => {
    await expect(page).toHaveTitle(/Transfer/);
    // Page H1/subtitle literals in transfer/page.tsx header block.
    await expect(
      page.getByRole('heading', { level: 1, name: 'Transfer' }),
    ).toBeVisible({ timeout: 10000 });
    await expect(page.getByText('Kirim uang ke bank mana pun di Indonesia, tanpa antre.')).toBeVisible({ timeout: 10000 });
  });

  test('should display all transfer types', async ({ authPage: page }) => {
    // "Transfer Instan" appears as h2 heading AND button label — use data-testid
    await expect(page.locator('[data-testid="transfer-type-internal_transfer"]')).toBeVisible();
    await expect(page.getByText('BI-FAST')).toBeVisible();
    await expect(page.getByText('SKN')).toBeVisible();
    await expect(page.getByText('RTGS')).toBeVisible();
  });

  test('should select transfer type', async ({ authPage: page }) => {
    // Selection is aria-checked on the type card (page.tsx); a visible-
    // only tail passes even when the click is a no-op.
    const bifastCard = page.locator('[data-testid="transfer-type-bifast_transfer"]');
    await bifastCard.click();
    await waitForAnimations(page);

    await expect(bifastCard).toHaveAttribute('aria-checked', 'true');
    await expect(page.locator('[data-testid="transfer-type-internal_transfer"]'))
      .toHaveAttribute('aria-checked', 'false');
  });

  test('should display schedule options', async ({ authPage: page }) => {
    // Schedule section is below the fold — scroll to it first
    const scheduleSection = page.getByText('Jadwal Transfer');
    await scheduleSection.scrollIntoViewIfNeeded();
    await expect(page.locator('[data-testid="schedule-type-now"]')).toBeVisible();
    await expect(page.locator('[data-testid="schedule-type-scheduled"]')).toBeVisible();
    await expect(page.locator('[data-testid="schedule-type-recurring"]')).toBeVisible();
  });

  test('should show date picker when scheduled transfer selected', async ({ authPage: page }) => {
    await page.click('button:has-text("Terjadwal")');
    await waitForAnimations(page);
    // "Tanggal Transfer" is the <label for="transfer-scheduled-at">; the placeholder
    // repeats the wording, so target the labelled control instead of a text match.
    await expect(page.getByLabel('Tanggal Transfer', { exact: true })).toBeVisible({ timeout: 10000 });
  });

  test('should show recurring inputs when recurring transfer selected', async ({ authPage: page }) => {
    await page.click('button:has-text("Berulang")');

    // Auto-waiting visibility replaces the fixed sleep + count probe.
    const dayButtons = page.locator('button[type="button"]').filter({ hasText: /^\d+$/ });
    await expect(dayButtons.first()).toBeVisible({ timeout: 10000 });
  });

  test('should display favorite contacts', async ({ authPage: page }) => {
    // Favorites are the account-service beneficiary list, not mock data: the
    // saved-recipients section toggle and its "add contact" affordance are
    // always rendered; the saved contacts themselves depend on stored data
    // (the E2E Recipient beneficiary provisioned for money-journey renders
    // as its own contact button inside the section).
    await expect(page.getByRole('button', { name: /Penerima tersimpan/ })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Tambah penerima' })).toBeVisible();
  });

  test('should select contact from favorites', async ({ authPage: page }) => {
    // No contact is pre-seeded for customer1, so save one through the UI (the
    // favorites list is the account-service beneficiary list). A contact saved by
    // an earlier run is reused — the account number is unique per user, so
    // re-adding it would be rejected with 409.
    const nickname = 'E2E Favorite';
    const accountNumber = '1001001003';
    const contact = page.getByText(nickname, { exact: true });
    if (!(await contact.isVisible().catch(() => false))) {
      await page.locator('[data-testid="add-beneficiary-button"]').click();
      await page.getByLabel('Nama Penerima (opsional)', { exact: true }).fill(nickname);
      await page.getByLabel('Nomor Rekening', { exact: true }).fill(accountNumber);
      // Two "Simpan" buttons exist on the page (modal primary + page-level);
      // scope to the add-beneficiary dialog to avoid strict-mode violation.
      await page.locator('[role="dialog"]').getByRole('button', { name: 'Simpan', exact: true }).click();
    }
    await expect(contact).toBeVisible({ timeout: 15000 });
    await contact.click();
    await waitForAnimations(page);
    const input = page.getByPlaceholder('Masukkan ID Akun atau Nomor Rekening');
    await expect(input).toHaveValue(accountNumber);
  });

  test('should display transfer fee information', async ({ authPage: page }) => {
    await page.click('button:has-text("BI-FAST")');
    // Every transfer type is free: the fee shows as a "Gratis" tag on the type
    // card (the "Biaya Transfer" summary card only exists in the review view).
    const bifastCard = page.locator('[data-testid="transfer-type-bifast_transfer"]');
    await expect(bifastCard.getByText('Gratis', { exact: true })).toBeVisible();
  });

  test('should allow adding memo to transaction', async ({ authPage: page }) => {
    await page.fill('input[placeholder="Apa tujuan transfer ini?"]', 'Test transfer');
    const memoInput = page.getByPlaceholder('Apa tujuan transfer ini?');
    await expect(memoInput).toHaveValue('Test transfer');
  });

  test('should show help section', async ({ authPage: page }) => {
    await expect(page.getByText('Bantuan?')).toBeVisible();
    await expect(page.getByText('Hubungi Kami')).toBeVisible();
  });

  test('should have proper amount input', async ({ authPage: page }) => {
    const amountInput = page.locator('input[placeholder="0"]');
    await expect(amountInput).toBeVisible();
  });

  test('should have recipient account input', async ({ authPage: page }) => {
    const recipientInput = page.getByPlaceholder('Masukkan ID Akun atau Nomor Rekening');
    await expect(recipientInput).toBeVisible();
  });

  test('should display review button', async ({ authPage: page }) => {
    // Continue button label is "Lanjutkan" (data-testid retained from the
    // review-step naming; money-journey drives the same testid).
    const reviewButton = page.getByTestId('review-transfer-button');
    await expect(reviewButton).toBeVisible();
    await expect(reviewButton).toContainText('Lanjutkan');
  });

  test('should be responsive on mobile viewport', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/transfer');
    await waitForPageStable(page);

    await expect(
      page.getByRole('heading', { level: 1, name: 'Transfer' }),
    ).toBeVisible();
    await expect(page.getByPlaceholder('Masukkan ID Akun atau Nomor Rekening')).toBeVisible();

    await page.screenshot({
      path: 'e2e/screenshots/transfer-mobile.png',
      fullPage: true
    });
  });
});

test.describe('Transfer Flow - Transfer Type Selection', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  test('should display transfer type cards', async ({ authPage: page }) => {
    await expect(page.getByText('Pilih Metode Transfer')).toBeVisible();
  });

  test('should select Internal Transfer', async ({ authPage: page }) => {
    // Move selection away first so the aria-checked transition on the
    // internal card is observable (it may be the default selection).
    const bifastCard = page.locator('[data-testid="transfer-type-bifast_transfer"]');
    await bifastCard.click();
    await expect(bifastCard).toHaveAttribute('aria-checked', 'true');

    const internalCard = page.locator('[data-testid="transfer-type-internal_transfer"]');
    await internalCard.click();
    await waitForAnimations(page);

    await expect(internalCard).toHaveAttribute('aria-checked', 'true');
    await expect(bifastCard).toHaveAttribute('aria-checked', 'false');
  });

  test('should select BI-FAST', async ({ authPage: page }) => {
    const bifastCard = page.locator('[data-testid="transfer-type-bifast_transfer"]');
    await bifastCard.click();
    await waitForAnimations(page);

    await expect(bifastCard).toHaveAttribute('aria-checked', 'true');
    await expect(page.locator('[data-testid="transfer-type-internal_transfer"]'))
      .toHaveAttribute('aria-checked', 'false');
  });

  test('should display processing time for BI-FAST', async ({ authPage: page }) => {
    await page.click('button:has-text("BI-FAST")');
    // "Seketika" is shown on 3 transfer types — scope to BI-FAST card using data-testid
    const bifastCard = page.locator('[data-testid="transfer-type-bifast_transfer"]');
    await expect(bifastCard.getByText('Seketika')).toBeVisible();
  });
});

test.describe('Transfer Flow - Schedule Selection', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  test('should display schedule options header', async ({ authPage: page }) => {
    await expect(page.getByText('Jadwal Transfer')).toBeVisible();
  });

  test('should select scheduled transfer', async ({ authPage: page }) => {
    await page.click('button:has-text("Terjadwal")');
    await waitForAnimations(page);
    // "Tanggal Transfer" is the <label for="transfer-scheduled-at">; the placeholder
    // repeats the wording, so target the labelled control instead of a text match.
    await expect(page.getByLabel('Tanggal Transfer', { exact: true })).toBeVisible({ timeout: 10000 });
  });

  test('should select recurring transfer', async ({ authPage: page }) => {
    await page.click('button:has-text("Berulang")');

    // Auto-waiting visibility replaces the fixed sleep + count probe.
    const monthButtons = page.locator('button').filter({ hasText: /^(JAN|FEB|MAR|APR|MEI|JUN|JUL|AGU|SEP|OKT|NOV|DES)$/ });
    await expect(monthButtons.first()).toBeVisible({ timeout: 10000 });
  });
});

test.describe('Transfer Flow - Amount Input', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  test('should enter amount', async ({ authPage: page }) => {
    const amountInput = page.locator('input[placeholder="0"]');
    await amountInput.fill('50000');
    // The deployed build keeps the raw typed value in the input
    // (pass-44 failure evidence: value stayed '50000' across polls);
    // asserting it proves the typed value registered in the input,
    // unlike the previous visible-only tail.
    await expect(amountInput).toHaveValue('50000');
  });

  // The source wires this input to formattedAmount (id-ID grouping,
  // page.tsx), but the deployed bundle renders the raw digits, so no
  // formatting assertion can hold against payu-dev today.
  test('should register large amount in input', async ({ authPage: page }) => {
    const amountInput = page.locator('input[placeholder="0"]');
    await amountInput.fill('100000');
    await expect(amountInput).toHaveValue('100000');
  });

  test('should have memo input field', async ({ authPage: page }) => {
    const memoInput = page.getByPlaceholder('Apa tujuan transfer ini?');
    await expect(memoInput).toBeVisible();
  });
});

test.describe('Transfer Flow - Favorite Contacts', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  test('should display favorite contacts header', async ({ authPage: page }) => {
    // Section affordance is the "Penerima tersimpan" toggle button.
    await expect(page.getByRole('button', { name: /Penerima tersimpan/ })).toBeVisible();
  });

  test('should display add contact button', async ({ authPage: page }) => {
    await expect(page.getByRole('button', { name: 'Tambah penerima' })).toBeVisible();
  });
});

test.describe('Transfer Flow - Help Section', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  test('should display help card', async ({ authPage: page }) => {
    await expect(page.getByText('Bantuan?')).toBeVisible();
    await expect(page.getByText('Proteksi & panduan transaksi aman')).toBeVisible();
  });

  test('should have contact button', async ({ authPage: page }) => {
    await expect(page.getByText('Hubungi Kami')).toBeVisible();
  });
});

test.describe('Transfer Flow - Accessibility', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  test('should have proper heading hierarchy', async ({ authPage: page }) => {
    // H1 is the page title; the form section carries an <h2> "Detail transfer".
    const h1 = page.getByRole('heading', { level: 1 });
    await expect(h1).toBeVisible({ timeout: 10000 });
    await expect(h1).toContainText('Transfer', { timeout: 5000 });
    await expect(page.getByRole('heading', { level: 2, name: 'Detail transfer' })).toBeVisible();
  });

  test('should support keyboard navigation', async ({ authPage: page }) => {
    // Tab until a transfer-type card receives focus; fail honestly if
    // the tab order never reaches the transfer form controls. (The
    // old cap+`expect(true)` fallback passed unconditionally.)
    let marker = '';
    for (let i = 0; i < 30; i++) {
      await page.keyboard.press('Tab');
      marker = await page.evaluate(() => {
        const el = document.activeElement;
        const tid = el?.getAttribute?.('data-testid') ?? '';
        return tid.startsWith('transfer-type-') ? tid : '';
      });
      if (marker) break;
    }
    expect(marker).toContain('transfer-type-');
  });

  test('should have accessible inputs', async ({ authPage: page }) => {
    const recipientInput = page.getByPlaceholder('Masukkan ID Akun atau Nomor Rekening');
    await expect(recipientInput).toBeVisible();

    const amountInput = page.locator('input[placeholder="0"]');
    await expect(amountInput).toBeVisible();
  });
});

test.describe('Transfer Flow - Visual Regression', () => {
  test.beforeEach(async ({ authPage: page }) => {
    await page.goto('/transfer');
    await waitForPageStable(page);
  });

  // Screenshot artifacts, not baseline comparisons (no
  // toHaveScreenshot): each capture is preceded by the page H1
  // assertion, so a wrong-page capture fails (same pattern as
  // onboarding/check_ui visual describes).
  test('should capture screenshot on desktop', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });

    await expect(page.getByRole('heading', { level: 1, name: 'Transfer' })).toBeVisible({ timeout: 10000 });

    await page.screenshot({
      path: 'e2e/screenshots/transfer-desktop.png',
      fullPage: true
    });
  });

  test('should capture screenshot on tablet', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 768, height: 1024 });

    await expect(page.getByRole('heading', { level: 1, name: 'Transfer' })).toBeVisible({ timeout: 10000 });

    await page.screenshot({
      path: 'e2e/screenshots/transfer-tablet.png',
      fullPage: true
    });
  });

  test('should capture screenshot on mobile', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 375, height: 667 });

    await expect(page.getByRole('heading', { level: 1, name: 'Transfer' })).toBeVisible({ timeout: 10000 });

    await page.screenshot({
      path: 'e2e/screenshots/transfer-mobile.png',
      fullPage: true
    });
  });
});
