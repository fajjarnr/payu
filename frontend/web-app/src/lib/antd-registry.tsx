'use client';

import { useState, type ReactNode } from 'react';
import { useServerInsertedHTML } from 'next/navigation';
import { createCache, extractStyle, StyleProvider } from '@ant-design/cssinjs';

/**
 * Collect Ant Design CSS-in-JS rules during SSR and inject them into <head>
 * before first paint. Without this, the grid styles arrive after hydration and
 * the landing page produces a 0.6 layout shift.
 */
export default function AntdRegistry({ children }: { children: ReactNode }) {
  const [cache] = useState(() => createCache());

  useServerInsertedHTML(() => (
    <style
      id="antd-cssinjs"
      dangerouslySetInnerHTML={{ __html: extractStyle(cache, { plain: true }) }}
    />
  ));

  return <StyleProvider layer cache={cache}>{children}</StyleProvider>;
}
