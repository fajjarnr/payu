/**
 * SESSION-STORM-001: a dead session must not turn into a request storm.
 *
 * When the BFF refresh fails, every later 401 used to fire another refresh
 * attempt and another `auth:session-expired` event. After the first failure
 * the interceptor now fails fast for a cooldown window and dispatches the
 * event once. Each test re-imports the module so the cooldown starts fresh.
 */
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import type { InternalAxiosRequestConfig } from 'axios';
import type apiClient from '@/lib/api';

vi.mock('@/lib/notify', () => ({
  notify: { error: vi.fn() },
}));

let api: typeof apiClient;

function stubAdapter(status: number) {
  const calls: InternalAxiosRequestConfig[] = [];
  api.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
    calls.push(config);
    return Promise.reject(
      Object.assign(new Error(`Request failed with status code ${status}`), {
        config,
        response: { status, headers: {}, data: {}, config },
      }),
    );
  };
  return calls;
}

describe('SESSION-STORM-001: failed refresh stops the 401 storm', () => {
  beforeEach(async () => {
    // The cooldown lives in module state; a static import would leak it
    // across tests, so each test re-imports a fresh module instance.
    vi.resetModules();
    ({ default: api } = await import('@/lib/api'));
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({ ok: false, status: 401 }) as Response),
    );
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('attempts the BFF refresh once for a burst of 401s', async () => {
    stubAdapter(401);
    await expect(api.get('/transactions/accounts/1')).rejects.toBeDefined();
    await expect(api.get('/transactions/accounts/1')).rejects.toBeDefined();
    await expect(api.get('/transactions/accounts/1')).rejects.toBeDefined();
    expect(vi.mocked(fetch)).toHaveBeenCalledTimes(1);
  });

  it('dispatches auth:session-expired once per burst', async () => {
    const onExpired = vi.fn();
    window.addEventListener('auth:session-expired', onExpired);
    stubAdapter(401);
    await expect(api.get('/x')).rejects.toBeDefined();
    await expect(api.get('/x')).rejects.toBeDefined();
    window.removeEventListener('auth:session-expired', onExpired);
    expect(onExpired).toHaveBeenCalledTimes(1);
  });
});

describe('refresh succeeds but retry still 401', () => {
  beforeEach(async () => {
    // Module-level cooldown from the previous describe would leak without a
    // fresh import; stubAdapter/fetch are (re)installed per test below.
    vi.resetModules();
    ({ default: api } = await import('@/lib/api'));
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('refreshes once, retries once, then fails fast instead of looping', async () => {
    // BFF refresh returns 200 (e.g. token reported still fresh) but the
    // gateway keeps rejecting the token, so the retry also returns 401.
    // The adapter caps calls at 10 (then 500) so a looping interceptor
    // fails the assertions instead of hanging the suite.
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({ ok: true, status: 200 }) as Response),
    );
    const calls: InternalAxiosRequestConfig[] = [];
    api.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
      calls.push(config);
      const status = calls.length > 10 ? 500 : 401;
      return Promise.reject(
        Object.assign(new Error(`Request failed with status code ${status}`), {
          config,
          response: { status, headers: {}, data: {}, config },
        }),
      );
    };

    await expect(api.get('/wallets/1/balance')).rejects.toBeDefined();
    await expect(api.get('/wallets/1/balance')).rejects.toBeDefined();
    await expect(api.get('/wallets/1/balance')).rejects.toBeDefined();

    // One refresh for the whole burst: after the post-refresh retry 401s,
    // the session is treated as dead and later 401s fail fast.
    expect(vi.mocked(fetch)).toHaveBeenCalledTimes(1);
    expect(calls.length).toBeLessThanOrEqual(5);
  });
});
