import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

/**
 * Unknown URLs must match a real [locale] segment so the not-found boundary
 * renders dynamically with the per-request CSP nonce. Without the catch-all,
 * Next.js serves the static /_not-found document whose inline flight scripts
 * have no nonce and are blocked by `script-src 'nonce-…'` (React #412
 * "Connection closed." on hydration).
 */
const CATCH_ALL = join(process.cwd(), 'src/app/[locale]/[...rest]/page.tsx');

describe('unknown locale routes render dynamically', () => {
  it('has a [locale]/[...rest] catch-all page', () => {
    expect(existsSync(CATCH_ALL)).toBe(true);
  });

  it('delegates to the not-found boundary', () => {
    expect(readFileSync(CATCH_ALL, 'utf8')).toMatch(
      /import\s*{\s*notFound\s*}\s*from\s*'next\/navigation'/,
    );
    expect(readFileSync(CATCH_ALL, 'utf8')).toContain('notFound()');
  });
});
