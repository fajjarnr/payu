/**
 * Normalize the operator-set `WS_URL` env into a safe `wss://host[:port]`
 * origin, or `undefined` when unset/malformed. Shared by the CSP builder
 * (proxy.ts connect-src) and the ws-ticket route (response `wsUrl`) so
 * both surfaces validate identically — a malformed value must never reach
 * a CSP directive or a browser WebSocket URL.
 */
const WS_URL_PATTERN = /^wss:\/\/[A-Za-z0-9.-]+(?::\d+)?$/;

export function normalizeWsUrl(value: string | undefined): string | undefined {
  const trimmed = value?.replace(/\/+$/, "");
  return trimmed && WS_URL_PATTERN.test(trimmed) ? trimmed : undefined;
}
