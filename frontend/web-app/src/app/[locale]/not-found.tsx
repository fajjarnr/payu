'use client';

import { useTranslations } from 'next-intl';
import { usePathname } from 'next/navigation';
import { BRAND_HOVER, DARK_BRAND_HOVER } from '@/theme/tokens';
import { useUIStore } from '@/stores';
import { Button, Space, Typography } from 'antd';
import DashboardLayout from '@/components/DashboardLayout';
import { createLocaleHref } from '@/lib/navigation';
import { usesAppShell } from '@/lib/app-shell-routes';

/**
 * QAMVP-019: 404 page for unknown routes. Composition follows
 * figcraft/web/not-found.html: centered brand mark, oversized status,
 * title, lead and a primary/secondary action pair.
 */
export default function NotFoundPage() {
  const t = useTranslations('errors');
  const pathname = usePathname();
  const isDark = useUIStore((s) => s.theme === 'dark');

  const card = (
    <div
      style={{
        minHeight: '60vh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 24,
        background: 'var(--ant-color-bg-layout)',
        viewTransitionName: 'not-found-panel',
      }}
    >
      <div className="animate-amount-settle" style={{ width: '100%', maxWidth: 460, textAlign: 'center' }}>
        <div style={{ display: 'flex', justifyContent: 'center', marginBottom: 24 }}>
          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <span style={{ fontWeight: 700, fontSize: 20, letterSpacing: '-0.02em' }}>PayU</span>
            <span
              aria-hidden="true"
              style={{
                width: 8,
                height: 8,
                borderRadius: '50%',
                background: 'var(--ant-color-primary)',
                display: 'inline-block',
              }}
            />
          </span>
        </div>

        <div
          aria-hidden="true"
          className="animate-amount-settle"
          style={{
            fontSize: 'clamp(4rem, 12vw, 7rem)',
            fontWeight: 600,
            letterSpacing: '-0.04em',
            lineHeight: 1,
            color: isDark ? DARK_BRAND_HOVER : BRAND_HOVER,
          }}
        >
          404
        </div>

        <Typography.Title level={1} style={{ marginTop: 16, marginBottom: 8 }}>
          {t('notFound')}
        </Typography.Title>
        <Typography.Paragraph type="secondary" style={{ marginBottom: 24 }}>
          {t('notFoundDescription')}
        </Typography.Paragraph>

        <Space size={12} wrap style={{ justifyContent: 'center' }}>
          <Button href={createLocaleHref("/dashboard")} type="primary" size="large">
            {t('backDashboard')}
          </Button>
          <Button href={createLocaleHref("/")} size="large">
            {t('backHome')}
          </Button>
        </Space>
      </div>
    </div>
  );

  // Same reason as the error boundary: the 404 replaces the page, so without
  // the shell the app frame disappears on a mistyped URL.
  if (!usesAppShell(pathname)) return card;
  return <DashboardLayout>{card}</DashboardLayout>;
}
