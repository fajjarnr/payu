'use client';

import { Card } from 'antd';
import type { ReactNode } from 'react';

export interface DataTableCardProps {
  title?: ReactNode;
  extra?: ReactNode;
  children: ReactNode;
}

/** Shared backoffice table shell: zero body padding + max-content horizontal scroll.
 *  The card head wraps so a long title and its actions never clip each other
 *  on narrow screens (same fix as the design's `.panel-head`). */
export default function DataTableCard({ title, extra, children }: DataTableCardProps) {
  return (
    <Card
      className="animate-amount-settle"
      title={title}
      extra={extra}
      styles={{
        header: { flexWrap: 'wrap', gap: 8 },
        body: { padding: 0, overflow: 'auto' },
      }}
    >
      <div style={{ overflowX: 'auto' }}>{children}</div>
    </Card>
  );
}
