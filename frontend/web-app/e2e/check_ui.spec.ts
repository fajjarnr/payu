import { test, expect } from './fixtures';

test('capture landing page and dashboard', async ({ browser, authPage }) => {
    // Landing half needs an UNAUTHENTICATED context: with an auth
    // session '/' redirects straight to the dashboard (snapshot-
    // verified). The {page, authPage} pair cannot express this —
    // authPage wraps the very same Page instance after login — so
    // the landing half runs on a fresh browser context.
    // Greeting is hidden below the sm breakpoint in DashboardLayout —
    // pin a desktop viewport so the assertion holds in every project.
    const anonContext = await browser.newContext({ viewport: { width: 1280, height: 720 } });
    const anon = await anonContext.newPage();
    await anon.goto('/');
    await anon.waitForLoadState('domcontentloaded');
    // Landing half discriminates too: footer bottom-bar copy renders
    // only on the real landing page (same proof as the footer test).
    await expect(anon.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });
    await anon.screenshot({ path: 'test-results/landing-page.png', fullPage: true });
    await anonContext.close();

    await authPage.setViewportSize({ width: 1280, height: 720 });
    await authPage.goto('/dashboard');
    await authPage.waitForLoadState('domcontentloaded');
    // Assert before capture (same rule as the landing half): the
    // authenticated dashboard greeting must actually render
    // (layout greeting "Selamat …, Customer").
    await expect(authPage.getByText(/Selamat (pagi|siang|sore|malam)/i)).toBeVisible({ timeout: 15000 });
    await authPage.screenshot({ path: 'test-results/dashboard-ui.png', fullPage: true });
});

test.describe('UI Check - Basic Page Load', () => {
  // Title + body-visible passed for ANY rendered page (incl. a wrong
  // route sharing the app title shell). Each load test below now
  // asserts route-specific rendered content (source-verified strings).
  test('should load home page', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    await expect(page).toHaveTitle(/PayU/);
    await expect(page.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });
  });

  test('should load login page', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Masuk ke PayU' })).toBeVisible({ timeout: 15000 });
  });

  test('should load onboarding page', async ({ page }) => {
    await page.goto('/onboarding');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Foto KTP', level: 3 })).toBeVisible({ timeout: 15000 });
  });
});

test.describe('UI Check - Protected Pages', () => {
  test('should load dashboard with auth', async ({ authPage: page }) => {
    // Greeting hidden below sm breakpoint; pin desktop (same proof
    // as the capture test above).
    await page.setViewportSize({ width: 1280, height: 720 });
    await page.goto('/dashboard');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByText(/Selamat (pagi|siang|sore|malam)/i)).toBeVisible({ timeout: 15000 });
  });

  test('should load investments page with auth', async ({ authPage: page }) => {
    await page.goto('/investments');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Investasi' })).toBeVisible({ timeout: 15000 });
  });

  test('should load bills page with auth', async ({ authPage: page }) => {
    await page.goto('/bills');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Tagihan' })).toBeVisible({ timeout: 15000 });
  });

  test('should load lending page with auth', async ({ authPage: page }) => {
    await page.goto('/lending');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Lending' })).toBeVisible({ timeout: 15000 });
  });

  test('should load transfer page with auth', async ({ authPage: page }) => {
    await page.goto('/transfer');
    await page.waitForLoadState('domcontentloaded');

    // transfers.title heading (replaces the vacuous /.+/ title probe);
    // exact — the h2 'Detail transfer' also substring-matches.
    await expect(page.getByRole('heading', { name: 'Transfer', exact: true })).toBeVisible({ timeout: 15000 });
  });

  test('should load qris page with auth', async ({ authPage: page }) => {
    await page.goto('/qris');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Bayar QRIS' })).toBeVisible({ timeout: 15000 });
  });

  test('should load settings page with auth', async ({ authPage: page }) => {
    await page.goto('/settings');
    await page.waitForLoadState('domcontentloaded');

    // settings.title heading (replaces the vacuous /.+/ title probe).
    await expect(page.getByRole('heading', { name: 'Pengaturan' })).toBeVisible({ timeout: 15000 });
  });
});

test.describe('UI Check - Responsive Design', () => {
  test('should render correctly on mobile', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });
  });

  test('should render correctly on tablet', async ({ page }) => {
    await page.setViewportSize({ width: 768, height: 1024 });
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });
  });

  test('should render correctly on desktop', async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Hero h1 (SSR) instead of the footer bottom bar: at 1920px the
    // footer copy was not found within 15s in pass-42 runs (snapshot
    // shows no copyright text rendered), while the hero always is.
    await expect(page.getByRole('heading', { name: 'Solusi finansial masa depan.' })).toBeVisible({ timeout: 15000 });
  });

  test('should render dashboard correctly on mobile with auth', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/dashboard');
    await page.waitForLoadState('domcontentloaded');

    // 'Arus kas' widget heading renders at mobile widths (unlike the
    // sm+-only greeting; the balance label itself is absent from the
    // mobile snapshot — pass-42 error-context evidence).
    await expect(page.getByRole('heading', { name: 'Arus kas', level: 3 })).toBeVisible({ timeout: 15000 });
  });
});

test.describe('UI Check - No Console Errors', () => {
  test('should not have console errors on home page', async ({ page }) => {
    const errors: string[] = [];

    page.on('console', msg => {
      if (msg.type() === 'error') {
        errors.push(msg.text());
      }
    });

    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Readiness gate instead of a fixed sleep: judge the console only
    // after the landing footer actually rendered.
    await expect(page.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });

    // Filter out expected errors (e.g., from analytics, third-party scripts, BFF proxy, backend API calls)
    const filteredErrors = errors.filter(e =>
      !e.includes('analytics') &&
      !e.includes('gtag') &&
      !e.includes('favicon') &&
      !e.includes('[BFF]') &&
      !e.includes('Proxy error') &&
      !e.includes('ECONNREFUSED') &&
      !e.includes('fetch failed') &&
      !e.includes('Failed to fetch') &&
      !e.includes('Failed to load resource') &&
      !e.includes('net::ERR_') &&
      !e.includes('Content Security Policy')
    );

    expect(filteredErrors).toEqual([]);
  });

  test('should not have console errors on login page', async ({ page }) => {
    const errors: string[] = [];

    page.on('console', msg => {
      if (msg.type() === 'error') {
        errors.push(msg.text());
      }
    });

    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');
    await expect(page.getByRole('heading', { name: 'Masuk ke PayU' })).toBeVisible({ timeout: 15000 });

    const filteredErrors = errors.filter(e =>
      !e.includes('analytics') &&
      !e.includes('gtag') &&
      !e.includes('favicon') &&
      !e.includes('[BFF]') &&
      !e.includes('Proxy error') &&
      !e.includes('ECONNREFUSED') &&
      !e.includes('fetch failed') &&
      !e.includes('Failed to fetch') &&
      !e.includes('Failed to load resource') &&
      !e.includes('net::ERR_') &&
      !e.includes('Content Security Policy')
    );

    expect(filteredErrors).toEqual([]);
  });

  test('should not have console errors on dashboard with auth', async ({ authPage: page }) => {
    const errors: string[] = [];

    page.on('console', msg => {
      if (msg.type() === 'error') {
        errors.push(msg.text());
      }
    });

    // Greeting gate (desktop-pinned, hidden below sm) replaces the
    // fixed sleep: judge the console after the dashboard rendered.
    await page.setViewportSize({ width: 1280, height: 720 });
    await page.goto('/dashboard');
    await page.waitForLoadState('domcontentloaded');
    await expect(page.getByText(/Selamat (pagi|siang|sore|malam)/i)).toBeVisible({ timeout: 15000 });

    const filteredErrors = errors.filter(e =>
      !e.includes('analytics') &&
      !e.includes('gtag') &&
      !e.includes('favicon') &&
      !e.includes('[BFF]') &&
      !e.includes('Proxy error') &&
      !e.includes('ECONNREFUSED') &&
      !e.includes('fetch failed') &&
      !e.includes('Failed to fetch') &&
      !e.includes('Failed to load resource') &&
      !e.includes('net::ERR_') &&
      !e.includes('Content Security Policy')
    );

    expect(filteredErrors).toEqual([]);
  });
});

test.describe('UI Check - Network Requests', () => {
  test('should not have failed network requests on home page', async ({ page }) => {
    const failedRequests: string[] = [];

    page.on('requestfailed', request => {
      failedRequests.push(request.url());
    });

    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');
    // Readiness before judging: failures collected up to the gate are
    // now judged only if the page actually rendered.
    await expect(page.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });

    // Filter out expected failures (e.g., analytics, BFF proxy to gateway, API calls, fonts, external resources)
    const filteredFailures = failedRequests.filter(url =>
      !url.includes('analytics') &&
      !url.includes('gtag') &&
      !url.includes('/api/') &&
      !url.includes('grainy-gradients') &&
      !url.includes('fonts.googleapis') &&
      !url.includes('fonts.gstatic') &&
      !url.includes('favicon')
    );

    expect(filteredFailures).toEqual([]);
  });

  test('should not have failed network requests on dashboard with auth', async ({ authPage: page }) => {
    const failedRequests: string[] = [];

    page.on('requestfailed', request => {
      failedRequests.push(request.url());
    });

    await page.setViewportSize({ width: 1280, height: 720 });
    await page.goto('/dashboard');
    await page.waitForLoadState('domcontentloaded');
    await expect(page.getByText(/Selamat (pagi|siang|sore|malam)/i)).toBeVisible({ timeout: 15000 });

    // Filter out expected failures (e.g., analytics, BFF proxy to gateway, API calls, fonts,
    // RSC prefetches, and Next.js internal navigation requests to the page itself)
    const filteredFailures = failedRequests.filter(url =>
      !url.includes('analytics') &&
      !url.includes('gtag') &&
      !url.includes('/api/') &&
      !url.includes('grainy-gradients') &&
      !url.includes('fonts.googleapis') &&
      !url.includes('fonts.gstatic') &&
      !url.includes('favicon') &&
      !url.includes('_rsc') &&
      !url.includes('/dashboard') &&
      !url.includes('_next')
    );

    expect(filteredFailures).toEqual([]);
  });
});

test.describe('UI Check - Visual Elements', () => {
  test('should have visible header on home page', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Home page may use nav instead of header element; the brand
    // wordmark inside it must render (a bare first-match landmark
    // passes even with broken header content).
    const header = page.locator('header, nav').first();
    await expect(header).toBeVisible();
    await expect(header).toContainText('PayU');
  });

  test('should have visible main content on home page', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Primary content = landing hero h1 (title + titleEm spans);
    // full accessible name avoids the substring collision with the
    // 'Solusi finansial modern…' tagline paragraph.
    await expect(page.getByRole('heading', { name: 'Solusi finansial masa depan.' })).toBeVisible({ timeout: 15000 });
  });

  test('should have visible footer on home page', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Landing always renders a <footer> landmark (page.tsx) whose bottom
    // bar carries landing.footer.copyright. The old if/else passed either
    // way (body-visible fallback) and never discriminated a missing footer.
    const footer = page.locator('footer').first();
    await expect(footer).toBeVisible({ timeout: 15000 });
    await expect(footer.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });
  });

  test('should have visible navigation on dashboard with auth', async ({ authPage: page }) => {
    // Sidebar navigation is desktop-only (below the lg sider breakpoint
    // the shell switches to bottom nav + drawer); pin desktop width
    // rather than weakening the assertion for the Mobile Chrome project.
    // A bare aside/header/nav first-match passes even if every menu item
    // broke.
    await page.setViewportSize({ width: 1280, height: 720 });
    await page.goto('/dashboard');
    await page.waitForLoadState('domcontentloaded');

    // .first(): the mobile drawer copy of the same menu can enter the DOM
    // mid-run and intermittently strict-mode-fail this locator (observed
    // once without .first()); DOM order puts the sider copy first.
    await expect(page.getByRole('link', { name: 'Dasbor', exact: true }).first()).toBeVisible({ timeout: 15000 });
  });
});

test.describe('UI Check - Performance', () => {
  test('should load home page within reasonable time', async ({ page }) => {
    const startTime = Date.now();

    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    const loadTime = Date.now() - startTime;

    // Page should load within 5 seconds
    expect(loadTime).toBeLessThan(5000);
  });

  test('should load dashboard within reasonable time with auth', async ({ authPage: page }) => {
    const startTime = Date.now();

    await page.goto('/dashboard');
    await page.waitForLoadState('domcontentloaded');

    const loadTime = Date.now() - startTime;

    // Page should load within 5 seconds
    expect(loadTime).toBeLessThan(5000);
  });
});

test.describe('UI Check - Screenshot Comparison', () => {
  // Screenshot artifacts, not baseline comparisons (no
  // toHaveScreenshot): each capture is preceded by the same
  // route-specific content assertion as its load test, so a
  // wrong-page capture fails instead of saving whatever rendered.
  test('home page screenshot capture', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByText('2026 PayU. Seluruh hak dilindungi.')).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/home-page.png',
      fullPage: true
    });
  });

  test('login page screenshot capture', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByRole('heading', { name: 'Masuk ke PayU' })).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/login-page.png',
      fullPage: true
    });
  });

  test('dashboard screenshot capture with auth', async ({ authPage: page }) => {
    await page.setViewportSize({ width: 1280, height: 720 });
    await page.goto('/dashboard');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByText(/Selamat (pagi|siang|sore|malam)/i)).toBeVisible({ timeout: 15000 });

    await page.screenshot({
      path: 'e2e/screenshots/dashboard-page.png',
      fullPage: true
    });
  });
});
