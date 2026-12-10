import axios, { isAxiosError } from 'axios';
import { notify as toast } from '@/lib/notify';

/**
 * PayU API Client — Secure BFF Proxy
 *
 * All requests go through the Next.js BFF proxy at /api/v1/[...path],
 * which reads the httpOnly cookie and attaches the Authorization header
 * server-side.  JWT tokens are NEVER accessible to client JavaScript.
 *
 * Auth flow (login/logout/refresh) uses separate BFF routes at /api/auth/*.
 */
const api = axios.create({
  baseURL: '/api/v1',
  headers: {
    'Content-Type': 'application/json',
  },
  withCredentials: true, // include httpOnly cookies in every request
});

export { isAxiosError };

// BUG-CROSS-003: Backend wraps responses in ApiResponse<T> = { success, data, message }.
// Frontend services expect response.data to be T directly, not the wrapper.
// This interceptor transparently unwraps so `response.data` always contains
// the inner payload regardless of whether the backend wraps it.
api.interceptors.response.use((response) => {
  const body = response.data;
  if (
    body &&
    typeof body === 'object' &&
    !Array.isArray(body) &&
    'success' in body &&
    'data' in body
  ) {
    response.data = body.data;
  }
  return response;
});

// BUG-FE-009 FIX: Encapsulated token refresh state to prevent global mutation issues
class TokenRefreshManager {
  private isRefreshing = false;
  private failedQueue: Array<{
    resolve: (value: unknown) => void;
    reject: (reason?: unknown) => void;
  }> = [];

  processQueue(error: unknown) {
    this.failedQueue.forEach(({ resolve, reject }) => {
      if (error) {
        reject(error);
      } else {
        resolve(undefined);
      }
    });
    this.failedQueue = [];
  }

  getIsRefreshing() { return this.isRefreshing; }
  setIsRefreshing(value: boolean) { this.isRefreshing = value; }

  addToQueue(resolve: (value: unknown) => void, reject: (reason?: unknown) => void) {
    this.failedQueue.push({ resolve, reject });
  }
}

const tokenRefreshManager = new TokenRefreshManager();

// Track retried requests to prevent infinite retry loops
const retriedRequests = new WeakSet<object>();
// SESSION-STORM-002: a WeakSet alone cannot recognise a retried request —
// axios mergeConfig creates a new config object for api(originalRequest),
// so the identity check misses the retry and a refresh that returns 200
// without fixing the token (BFF "still fresh" no-rotation answer) loops
// refresh -> retry 401 -> refresh forever. A flag on the config object
// itself survives the merge, like the classic axios `_retry` pattern.
const RETRIED_AFTER_REFRESH = '__payuRetriedAfterRefresh';

function hasRetriedAfterRefresh(config: unknown): boolean {
  return (
    typeof config === 'object' &&
    config !== null &&
    (config as Record<string, unknown>)[RETRIED_AFTER_REFRESH] === true
  );
}

function markRetriedAfterRefresh(config: unknown): void {
  if (typeof config === 'object' && config !== null) {
    (config as Record<string, unknown>)[RETRIED_AFTER_REFRESH] = true;
  }
}

// SESSION-STORM-001: once a refresh has failed the session is dead until the
// user signs in again. Without this window every re-render/remount re-fires
// its queries, each 401 triggers another refresh attempt, and one expired
// session turns into hundreds of doomed requests.
const SESSION_DEAD_MS = 30_000;
const EXPIRED_EVENT_DEBOUNCE_MS = 5_000;
let sessionDeadUntil = 0;
let lastExpiredEventAt = 0;

function markSessionDead(): void {
  sessionDeadUntil = Date.now() + SESSION_DEAD_MS;
}

function dispatchSessionExpired(locale: string): void {
  if (Date.now() - lastExpiredEventAt < EXPIRED_EVENT_DEBOUNCE_MS) return;
  lastExpiredEventAt = Date.now();
  window.dispatchEvent(new CustomEvent('auth:session-expired', { detail: { locale } }));
}

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error.config;

    if (error.response?.status === 401 && hasRetriedAfterRefresh(originalRequest)) {
      // This request already consumed its one refresh and the gateway still
      // rejects the token. The refresh endpoint saying OK is not proof the
      // token works (it may skip rotation for a "fresh" token), so treat the
      // session as dead: fail fast for the cooldown instead of refreshing
      // again on every retry cycle.
      markSessionDead();
      if (typeof window !== 'undefined') {
        dispatchSessionExpired('id');
      }
      return Promise.reject(error);
    }

    if (error.response?.status === 401 && Date.now() < sessionDeadUntil) {
      return Promise.reject(error);
    }

    if (error.response?.status === 401 && !retriedRequests.has(originalRequest)) {
      // Queue concurrent requests while a refresh is in-flight
      if (tokenRefreshManager.getIsRefreshing()) {
        return new Promise((resolve, reject) => {
          tokenRefreshManager.addToQueue(resolve, reject);
        }).then(() => {
          markRetriedAfterRefresh(originalRequest);
          return api(originalRequest);
        });
      }

      retriedRequests.add(originalRequest);
      markRetriedAfterRefresh(originalRequest);
      tokenRefreshManager.setIsRefreshing(true);

      try {
        // Ask BFF to rotate tokens (cookie → cookie, no JS exposure)
        const refreshRes = await fetch('/api/auth/refresh', {
          method: 'POST',
          credentials: 'include',
        });

        if (!refreshRes.ok) throw new Error('Refresh failed');

        tokenRefreshManager.processQueue(null);
        sessionDeadUntil = 0;
        return api(originalRequest); // retry with fresh cookie
      } catch (refreshError) {
        tokenRefreshManager.processQueue(refreshError);
        markSessionDead();
        if (typeof window !== 'undefined') {
          // Single-locale app (Indonesian only). BUG-FE-010: graceful event,
          // debounced so a burst of 401s dispatches it once.
          dispatchSessionExpired('id');
        }
        return Promise.reject(refreshError);
      } finally {
        tokenRefreshManager.setIsRefreshing(false);
      }
    }

    // RATELOOP-001: Never auto-retry 429. The server is explicitly asking us
    // to slow down; client-side retries (axios x3 + React Query) amplified one
    // throttled poll into a request storm with toast spam. Surface once, let
    // the query layer decide (4xx is not retried, see providers.tsx).
    if (error.response?.status === 429) {
      const retryAfter = error.response.headers?.['retry-after'];
      const retrySeconds = retryAfter ? Math.max(1, Math.ceil(parseInt(retryAfter, 10) || 1)) : 1;
      toast.error(`Terlalu banyak permintaan, coba lagi dalam ${retrySeconds} detik`, {
        duration: 5000,
      });
    }

    return Promise.reject(error);
  },
);

export default api;
