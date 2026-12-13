import { NextRequest } from 'next/server';
import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('next-intl/middleware', async () => {
  const { NextResponse } = await import('next/server');
  return { default: () => () => NextResponse.next() };
});

vi.mock('@/lib/edge-logger', () => ({
  edgeLogger: {
    info: vi.fn(),
    warn: vi.fn(),
    error: vi.fn(),
  },
}));

import { proxy } from '@/proxy';

describe('proxy authentication boundary', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('does not trust a forged access-token cookie for protected pages', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 401 })));

    const response = await proxy(new NextRequest('http://localhost/id/dashboard', {
      headers: { cookie: 'accessToken=forged' },
    }));

    expect(response.status).toBe(307);
    expect(response.headers.get('location')).toContain('/id/login');
  });

  it('validates access tokens and disables caching for protected pages', async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);

    const response = await proxy(new NextRequest('http://localhost/id/dashboard', {
      headers: { cookie: 'accessToken=valid' },
    }));

    expect(response.status).toBe(200);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url.toString()).toBe('http://gateway-service:8080/api/v1/auth/validate');
    expect(init).toMatchObject({
      headers: { Authorization: 'Bearer valid' },
      cache: 'no-store',
    });
    expect(response.headers.get('cache-control')).toBe('private, no-store');
  });

  it('does not force-logout on a transient validation failure (FE-PROXY-AUTH-001)', async () => {
    // Network timeout to the gateway — the active user must NOT be redirected to login.
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('gateway timeout')));

    const response = await proxy(new NextRequest('http://localhost/id/dashboard', {
      headers: { cookie: 'accessToken=valid' },
    }));

    expect(response.status).toBe(200);
    expect(response.headers.get('location')).toBeNull();
  });

  it('allows the runtime WS_URL origin in connect-src when configured', async () => {
    vi.stubEnv('WS_URL', 'wss://ws.example.com/');
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 200 })));

    const response = await proxy(new NextRequest('http://localhost/id/login'));

    const csp = response.headers.get('content-security-policy') ?? '';
    expect(csp).toContain('wss://ws.example.com;');
    expect(csp).not.toContain('wss://ws.example.com/;');
  });

  it('omits any wss origin from connect-src when WS_URL is unset or non-wss', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 200 })));

    vi.stubEnv('WS_URL', '');
    const unset = await proxy(new NextRequest('http://localhost/id/login'));
    expect(unset.headers.get('content-security-policy') ?? '').not.toContain('wss://');

    vi.stubEnv('WS_URL', 'https://evil.example.com');
    const nonWss = await proxy(new NextRequest('http://localhost/id/login'));
    expect(nonWss.headers.get('content-security-policy') ?? '').not.toContain('evil.example.com');
  });

  it('trims all trailing slashes from WS_URL in connect-src', async () => {
    vi.stubEnv('WS_URL', 'wss://ws.example.com//');
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 200 })));

    const response = await proxy(new NextRequest('http://localhost/id/login'));

    const csp = response.headers.get('content-security-policy') ?? '';
    expect(csp).toContain('wss://ws.example.com;');
    expect(csp).not.toContain('wss://ws.example.com/;');
  });

  it('omits malformed WS_URL values from connect-src', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 200 })));

    for (const bad of ['wss://*', 'wss://ws.example.com evil.com', 'wss://ws.example.com/ws']) {
      vi.stubEnv('WS_URL', bad);
      const response = await proxy(new NextRequest('http://localhost/id/login'));
      expect(response.headers.get('content-security-policy') ?? '').not.toContain('wss://');
    }
  });

  it('allows an explicit port in the WS_URL origin', async () => {
    vi.stubEnv('WS_URL', 'wss://ws.example.com:8443//');
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 200 })));

    const response = await proxy(new NextRequest('http://localhost/id/login'));

    expect(response.headers.get('content-security-policy') ?? '').toContain('wss://ws.example.com:8443;');
  });

  it('rehydrates an expired-access full reload via refresh instead of bouncing to login (RELAY-004)', async () => {
    // Full reload: expired access token, gateway 401, loopback refresh succeeds.
    // User must land with rotated cookies, not a login redirect (SPA navigation never hits proxy).
    const validateRes = new Response(null, { status: 401 });
    const refreshHeaders = new Headers();
    refreshHeaders.append('Set-Cookie', 'accessToken=new-access; Path=/; HttpOnly');
    refreshHeaders.append('Set-Cookie', 'refreshToken=new-refresh; Path=/; HttpOnly');
    const refreshRes = new Response(JSON.stringify({ success: true }), {
      status: 200,
      headers: refreshHeaders,
    });
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(validateRes)
      .mockResolvedValueOnce(refreshRes);
    vi.stubGlobal('fetch', fetchMock);

    const response = await proxy(new NextRequest('http://localhost/id/transfer', {
      headers: { cookie: 'accessToken=expired; refreshToken=valid' },
    }));

    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(response.headers.get('location')).toBeNull();
    const setCookies = response.headers.getSetCookie();
    expect(setCookies.some((c) => c.startsWith('accessToken=new-access'))).toBe(true);
  });
});
