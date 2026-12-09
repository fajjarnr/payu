'use client';

import { Typography } from 'antd';

/** Panel heading used above admin tables, matching the FigCraft admin pages. */
export default function PanelTitle({
  title,
  subtitle,
}: {
  title: string;
  subtitle?: string;
}) {
  return (
    <div style={{ minWidth: 0 }}>
      <Typography.Text strong style={{ fontSize: 16, letterSpacing: '-0.02em' }}>
        {title}
      </Typography.Text>
      {subtitle ? (
        <div>
          <Typography.Text type="secondary" style={{ fontSize: 13 }}>
            {subtitle}
          </Typography.Text>
        </div>
      ) : null}
    </div>
  );
}
