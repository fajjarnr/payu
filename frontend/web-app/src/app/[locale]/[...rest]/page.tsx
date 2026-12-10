import { notFound } from 'next/navigation';

/**
 * Catch-all for unknown paths under a locale.
 *
 * Without it, unmatched URLs are served by Next.js' static `/_not-found`
 * document, whose inline flight scripts are baked at build time without the
 * per-request CSP nonce (src/proxy.ts) and are blocked by `script-src
 * 'nonce-…'` - hydration dies with "Connection closed." (React #412).
 * Matching a real segment instead renders the [locale] not-found boundary
 * dynamically inside the force-dynamic layout, so the nonce is injected.
 */
export default function CatchAllNotFound(): never {
  notFound();
}
