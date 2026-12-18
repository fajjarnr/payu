'use client';

import { useEffect } from 'react';
import { flushSync } from 'react-dom';
import { withViewTransition } from '@/lib/motion';
import { theme, Alert, Button, Space, Typography } from 'antd';
import { useTranslations } from 'next-intl';
import { usePathname } from 'next/navigation';
import { Link, useRouter } from '@/lib/navigation';
import { AlertTriangle, ArrowLeft, Home, RefreshCw } from '@/components/icons';
import DashboardLayout from '@/components/DashboardLayout';
import { usesAppShell } from '@/lib/app-shell-routes';

export interface RouteErrorProps {
  error: Error & { digest?: string };
  reset: () => void;
}

/**
 * Shared route error fallback: one localized, token-driven screen for every
 * route segment (`error.tsx` re-exports this). Keeps the retry / back / home
 * affordances the previous per-route copies had, in one place. Composition
 * follows figcraft/web/error.html: centered brand mark, oversized status,
 * title, lead and an action pair.
 */
export default function RouteError({ error, reset }: RouteErrorProps) {
  const { token } = theme.useToken();
  const t = useTranslations('common');
  const router = useRouter();
  const pathname = usePathname();
  useEffect(() => {
    console.error('[RouteError]', error);
  }, [error]);

  const card = (
    <div
      style={{
        display: 'flex',
        minHeight: '60vh',
        alignItems: 'center',
        justifyContent: 'center',
        padding: token.paddingLG,
        background: token.colorBgLayout,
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
                background: token.colorPrimary,
                display: 'inline-block',
              }}
            />
          </span>
        </div>

        <div
          aria-hidden="true"
          className="animate-seal-lock"
          style={{
            width: 72,
            height: 72,
            margin: '0 auto',
            borderRadius: 24,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            background: token.colorErrorBg,
            color: token.colorError,
          }}
        >
          <AlertTriangle style={{ width: 36, height: 36 }} />
        </div>

        <Typography.Title level={1} style={{ marginTop: 20, marginBottom: 8 }}>
          {t('error')}
        </Typography.Title>
        <Typography.Paragraph type="secondary" style={{ marginBottom: 24 }}>
          {t('errorDescription')}
        </Typography.Paragraph>
        {error.digest ? (
          <Typography.Paragraph type="secondary" style={{ marginTop: -16, marginBottom: 24, fontSize: 12 }}>
            {t('referenceCode')}: {error.digest}
          </Typography.Paragraph>
        ) : null}

        {process.env.NODE_ENV === 'development' && (
          <Alert
            type="error"
            style={{ marginBottom: 24, textAlign: 'left' }}
            title={
              <Space orientation="vertical" size={4}>
                <Typography.Text strong style={{ fontSize: 12 }}>
                  {t('errorDetails')}
                </Typography.Text>
                <Typography.Text
                  type="danger"
                  style={{ fontSize: 12, wordBreak: 'break-word' }}
                >
                  {error.message}
                </Typography.Text>
                {error.digest && (
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    Digest: {error.digest}
                  </Typography.Text>
                )}
              </Space>
            }
          />
        )}

        <Button
          type="primary"
          size="large"
          block
          onClick={() => withViewTransition(() => flushSync(() => reset()))}
        >
          <RefreshCw style={{ marginRight: 8 }} aria-hidden="true" />
          {t('retry')}
        </Button>
        <Space size={token.marginSM} style={{ width: '100%', marginTop: token.marginSM }}>
          <Button block size="large" onClick={() => window.history.back()}>
            <ArrowLeft style={{ marginRight: 8 }} aria-hidden="true" />
            {t('back')}
          </Button>
          <Button block size="large" onClick={() => router.push('/dashboard')}>
            <Home style={{ marginRight: 8 }} aria-hidden="true" />
            {t('home')}
          </Button>
        </Space>

        <Typography.Paragraph type="secondary" style={{ fontSize: 12, marginTop: 24, marginBottom: 0 }}>
          <Link href="/support" style={{ color: 'inherit', textDecoration: 'underline' }}>
            {t('errorSupport')}
          </Link>
        </Typography.Paragraph>
      </div>
    </div>
  );

  // The boundary replaces the page component, and the shell lives inside the
  // page — so without this the whole app frame vanished on any page error.
  if (!usesAppShell(pathname)) return card;
  return <DashboardLayout>{card}</DashboardLayout>;
}
