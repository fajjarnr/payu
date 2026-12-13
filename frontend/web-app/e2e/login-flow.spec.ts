import { test, expect } from './fixtures';

test.describe('Login Flow', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');
  });

  test('should display login page correctly', async ({ page }) => {
    await expect(page).toHaveTitle(/PayU/);
    // Copy: messages/id.json -> auth.welcomeBack / auth.subtitle
    await expect(page.getByText('Masuk ke PayU')).toBeVisible();
    await expect(
      page.getByText('Lanjutkan dari perangkat mana pun, data Anda tetap sinkron.'),
    ).toBeVisible();
  });

  test('should have branding panel on desktop', async ({ page }, testInfo) => {
    // Branding column is xs={0} (hidden) on mobile viewports by design.
    test.skip(testInfo.project.name === 'Mobile Chrome', 'branding panel is desktop-only');
    // The branding column is an AntD <Col> (a plain div) with no landmark role and
    // no aria-label — target the brand copy text itself instead of a CSS selector.
    // Copy: messages/id.json -> auth.loginBrandQuote. Brand copy is
    // decorative marketing text, not a heading (A11Y-AUTHSHELL-HEADING-001):
    // AuthShell renders it as plain text before the form heading.
    const brandingTitle = page.getByText(/Uang Anda, tumbuh dengan tenang/);
    await expect(brandingTitle).toBeVisible();
  });

  test('should render the OIDC sign-in button and NO local password form (LOGIN-003)', async ({ page }) => {
    await expect(page.getByTestId('login-submit-button')).toBeVisible();
    await expect(page.getByPlaceholder('username123')).toHaveCount(0);
    await expect(page.getByPlaceholder('••••••••')).toHaveCount(0);
  });

  test('should have register link', async ({ page }) => {
    // Copy: messages/id.json -> auth.registerLink; next-intl Link
    // locale-prefixes the href (/id/onboarding on the deployed route).
    const registerLink = page.getByTestId('register-link');
    await expect(registerLink).toBeVisible();
    await expect(registerLink).toHaveText(/Buka rekening/);
    await expect(registerLink).toHaveAttribute('href', /\/id\/onboarding\/?$/);
  });

  test('should navigate to registration page', async ({ page }) => {
    await page.getByTestId('register-link').click();
    await expect(page).toHaveURL(/\/onboarding/);
  });

  test('should be responsive on mobile viewport', async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    await expect(page.getByText('Masuk ke PayU')).toBeVisible();
    await expect(page.getByTestId('login-submit-button')).toBeVisible();

    await page.screenshot({
      path: 'e2e/screenshots/login-mobile.png',
      fullPage: true
    });
  });

  test('should display security features on branding panel', async ({ page }, testInfo) => {
    // Same desktop-only branding column as above.
    test.skip(testInfo.project.name === 'Mobile Chrome', 'branding panel is desktop-only');
    // Copy: messages/id.json -> auth.features.* (passed to AuthShell by
    // the login form; auth.branding.* is a different screen's variant).
    await expect(page.getByText('Enkripsi end-to-end & biometrik')).toBeVisible();
    await expect(page.getByText('Tanpa biaya admin bulanan')).toBeVisible();
    await expect(page.getByText('Terdaftar dan diawasi OJK')).toBeVisible();
  });

  test('should show the secure-redirect note on the login form', async ({ page }) => {
    // The login form has no "or" divider; the explanation of the IdP
    // redirect (messages/id.json -> auth.oidcNote) sits between the
    // sign-in button block and the register block in the source.
    await expect(
      page.getByText('Anda akan diarahkan ke penyedia identitas aman kami.'),
    ).toBeVisible();
  });

  test('should have no account text with register link', async ({ page }) => {
    await expect(page.getByText('Belum punya akun?')).toBeVisible();
    await expect(page.getByTestId('register-link')).toBeVisible();
  });
});

test.describe('Login Flow - OIDC PKCE journey (LOGIN-003)', () => {
  test('sign-in button redirects to the BFF authorize endpoint', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    // Intercept the Keycloak authorize redirect to stop the flow at the IdP
    await page.route('**/realms/payu/protocol/openid-connect/auth?**', (route) =>
      route.fulfill({ status: 200, contentType: 'text/html', body: '<html><body>Keycloak login page</body></html>' }),
    );

    await page.click('[data-testid="login-submit-button"]');

    // The BFF must redirect to Keycloak's authorization endpoint
    await page.waitForURL('**/realms/payu/protocol/openid-connect/auth?**', { timeout: 10000 });
    const url = new URL(page.url());
    expect(url.searchParams.get('client_id')).toBe('payu-web-app');
    expect(url.searchParams.get('response_type')).toBe('code');
    expect(url.searchParams.get('code_challenge_method')).toBe('S256');
    expect(url.searchParams.get('code_challenge')).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(url.searchParams.get('redirect_uri')).toContain('/api/auth/callback');
  });

  test('callback with mismatched CSRF state never reaches the gateway', async ({ page }) => {
    await page.route('**/api/v1/auth/callback', () => { throw new Error('must not be called'); });

    // Drive the callback URL directly with a state that does not match the cookie
    await page.goto('/login');
    await page.evaluate(() => {
      document.cookie = 'oidc_state=expected-state-1234567890; path=/';
      document.cookie = 'pkce_verifier=abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789; path=/';
    });
    await page.goto('/api/auth/callback?code=x&state=attacker-state-123456789');
    await page.waitForURL('**/login?error=invalid_state**', { timeout: 10000 });
  });

  test('real login lands on the dashboard with httpOnly cookies (LOGIN-001)', async ({ authPage }) => {
    // Login itself is the shared fixture (fixtures/index.ts): hydration
    // wait, Keycloak form, and the temporary-password update page on a
    // fresh realm. Credential state is environment, not test logic:
    // fresh realm -> E2E_PASSWORD is the temp password and
    // E2E_NEW_PASSWORD the rotated value; rotated realm -> E2E_PASSWORD
    // is the rotated secret. A wrong credential must fail loudly here.
    expect(authPage.url()).toContain('/dashboard');
    const cookies = await authPage.context().cookies();
    const accessCookie = cookies.find((c) => c.name === 'accessToken');
    expect(accessCookie).toBeDefined();
    expect(accessCookie?.httpOnly).toBe(true);
    expect(accessCookie?.sameSite).toBe('Lax');
    const refreshCookie = cookies.find((c) => c.name === 'refreshToken');
    expect(refreshCookie?.httpOnly).toBe(true);
    // The PKCE verifier must be consumed (deleted)
    expect(cookies.find((c) => c.name === 'pkce_verifier')).toBeUndefined();
  });
});

test.describe('Login Flow - Accessibility', () => {
  test('should expose the sign-in form heading as the primary heading', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    // The form Title level={1} (auth.welcomeBack) is the page's only
    // heading at every viewport; the AuthShell brand copy is plain text
    // (demoted from h2 so it no longer precedes the h1 in DOM order).
    await expect(page.getByRole('heading')).toHaveCount(1);
    const h1 = page.getByRole('heading', { level: 1 });
    await expect(h1).toBeVisible();
    await expect(h1).toContainText('Masuk ke PayU');
  });

  test('should have keyboard navigation support', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    const signInButton = page.getByTestId('login-submit-button');
    const registerLink = page.getByTestId('register-link');

    await expect(signInButton).toBeVisible();
    await expect(registerLink).toBeVisible();

    await signInButton.focus();
    await expect(signInButton).toBeFocused();

    // DOM order after the button: forgot-password link, then register.
    const forgotLink = page.getByRole('link', { name: /Lupa kata sandi/ });
    await page.keyboard.press('Tab');
    await expect(forgotLink).toBeFocused();
    await page.keyboard.press('Tab');
    await expect(registerLink).toBeFocused();
  });
});
