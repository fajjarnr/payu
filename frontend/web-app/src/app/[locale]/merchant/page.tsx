'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { PartnerService, Partner } from '@/services/PartnerService';
import { withViewTransition } from '@/lib/motion';
import { Link } from '@/lib/navigation';
import { useTranslations } from 'next-intl';
import DashboardLayout from "@/components/DashboardLayout";
import { Alert, Button, Card, Col, Flex, Input, Row, Space, Tag, Typography } from 'antd';
import { Building2, Key, Mail, ShieldCheck, Loader2, Store, Copy, CheckCircle2 } from '@/components/icons';
import { useAuthStore } from '@/stores/authStore';
import { useUIStore } from '@/stores';
import {
  ON_BRAND,
  ON_LIME,
} from '@/theme/tokens';

const labelStyle: React.CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  color: 'var(--ant-color-text-secondary)',
  textTransform: 'uppercase',
  letterSpacing: '0.1em',
};

// FigCraft stat-card surface (styles.css .stat-card): label + icon chip on
// top, large tabular value below. Profile fields map onto the four slots;
// no sales figures are invented — the API exposes none for this page.
const statValueStyle: React.CSSProperties = {
  fontSize: 20,
  fontWeight: 600,
  letterSpacing: '-0.03em',
  lineHeight: 1.2,
  overflowWrap: 'anywhere',
};

function StatCard({
  icon,
  label,
  children,
}: {
  icon: React.ReactNode;
  label: string;
  children: React.ReactNode;
}) {
  return (
    <Card className="payu-participant-row" styles={{ body: { padding: 20 } }}>
      <Space orientation="vertical" size={14} style={{ width: '100%' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
          <Typography.Text type="secondary" style={{ fontSize: 14, fontWeight: 500 }}>
            {label}
          </Typography.Text>
          <span
            style={{
              display: 'grid',
              placeItems: 'center',
              width: 40,
              height: 40,
              borderRadius: 12,
              backgroundColor: 'var(--ant-color-primary-bg)',
              color: 'var(--ant-color-primary-text)',
              flex: 'none',
            }}
          >
            {icon}
          </span>
        </div>
        <div style={statValueStyle}>{children}</div>
      </Space>
    </Card>
  );
}

export default function MerchantDashboard() {
  const t = useTranslations('merchant');
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const { user: _user } = useAuthStore();
  const [partner, setPartner] = useState<Partner | null>(null);
  const [loading, setLoading] = useState(true);
  // R-06: a failed lookup must not read as "you are not registered".
  const [loadError, setLoadError] = useState(false);
  const [copiedClientId, setCopiedClientId] = useState(false);
  const copiedClientIdTimerRef = useRef<number | null>(null);
  useEffect(
    () => () => {
      if (copiedClientIdTimerRef.current !== null) {
        window.clearTimeout(copiedClientIdTimerRef.current);
      }
    },
    [],
  );

  const fetchPartner = useCallback(async () => {
    setLoading(true);
    setLoadError(false);
    try {
      // ponytail: email-based /me lookup; upgrade to owner_user_id if multi-tenant per user
      const data = await PartnerService.getMyPartner();
      withViewTransition(() =>
        flushSync(() => {
          setPartner(data);
          setLoading(false);
        }),
      );
    } catch (error) {
      console.error('Failed to fetch partner', error);
      withViewTransition(() =>
        flushSync(() => {
          setLoadError(true);
          setLoading(false);
        }),
      );
    }
  }, []);

  useEffect(() => {
    const frame = requestAnimationFrame(() => {
      void fetchPartner();
    });
    return () => cancelAnimationFrame(frame);
  }, [fetchPartner]);

  if (loading) {
    return (
      <DashboardLayout>
        <div
          role="status"
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            minHeight: 320,
            viewTransitionName: 'merchant-panel',
          }}
        >
          <Loader2 spin style={{ fontSize: 32, color: 'var(--ant-color-primary-text)' }} />
          <span className="sr-only">{t('loading')}</span>
        </div>
      </DashboardLayout>
    );
  }

  if (loadError) {
    return (
      <DashboardLayout>
        <div style={{ display: 'flex', justifyContent: 'center', paddingTop: 48, viewTransitionName: 'merchant-panel' }}>
          <Card style={{ width: '100%', maxWidth: 560 }} styles={{ body: { padding: 32 } }}>
            <Space orientation="vertical" size={16} style={{ width: '100%' }}>
              <Typography.Title level={1} style={{ margin: 0 }}>{t('title')}</Typography.Title>
              <Alert
                type="error"
                showIcon
                title={t('loadError')}
                action={
                  <Button size="small" onClick={() => void fetchPartner()}>
                    {t('retry')}
                  </Button>
                }
              />
            </Space>
          </Card>
        </div>
      </DashboardLayout>
    );
  }

  if (!partner) {
    return (
      <DashboardLayout>
        <div style={{ display: 'flex', justifyContent: 'center', paddingTop: 48, viewTransitionName: 'merchant-panel' }}>
          <Card style={{ width: '100%', maxWidth: 560 }} styles={{ body: { padding: 40 } }}>
            <Space orientation="vertical" size={24} align="center" style={{ width: '100%', textAlign: 'center' }}>
              <div style={{ width: 72, height: 72, backgroundColor: 'var(--ant-color-primary-bg)', borderRadius: 24, display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                <Building2 style={{ width: 36, height: 36, color: 'var(--ant-color-primary-text)' }} />
              </div>
              <Typography.Title level={1} style={{ margin: 0 }}>{t('title')}</Typography.Title>
              <Typography.Text type="secondary">{t('notRegistered')}</Typography.Text>
              <Link
                href="/merchant/register"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  height: 48,
                  padding: '0 24px',
                  borderRadius: 24,
                  backgroundColor: 'var(--ant-color-primary)',
                  color: onPrimary,
                  fontSize: 12,
                  fontWeight: 600,
                  textTransform: 'uppercase',
                  letterSpacing: '0.15em',
                  textDecoration: 'none',
                }}
              >
                {t('register')}
              </Link>
            </Space>
          </Card>
        </div>
      </DashboardLayout>
    );
  }

  return (
    <DashboardLayout>
      <Space
        orientation="vertical"
        size={24}
        style={{ width: '100%', viewTransitionName: 'merchant-panel' }}
      >
        {/* FigCraft page-head: title/subtitle left, merchant pill right. */}
        <Row justify="space-between" align="top" gutter={[16, 16]}>
          <Col>
            <Space orientation="vertical" size={4}>
              <Typography.Title level={1} style={{ margin: 0, fontSize: 32, fontWeight: 600, letterSpacing: '-0.025em' }}>{t('pageTitle')}</Typography.Title>
              <Typography.Text type="secondary">{t('subtitle')}</Typography.Text>
            </Space>
          </Col>
          <Col>
            <span
              style={{
                display: 'inline-flex',
                alignItems: 'center',
                gap: 8,
                height: 36,
                padding: '0 16px',
                borderRadius: 9999,
                border: '1px solid var(--ant-color-border-secondary)',
                backgroundColor: 'var(--ant-color-bg-container)',
                fontSize: 14,
                fontWeight: 500,
                color: 'var(--ant-color-text-secondary)',
                whiteSpace: 'nowrap',
              }}
            >
              <Store style={{ width: 16, height: 16, color: 'var(--ant-color-primary-text)' }} />
              {partner.name}
            </span>
          </Col>
        </Row>

        {/* Profile fields as the design's four stat cards. */}
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12} lg={6}>
            <StatCard icon={<Building2 style={{ width: 20, height: 20 }} />} label={t('merchantName')}>
              {partner.name}
            </StatCard>
          </Col>
          <Col xs={24} sm={12} lg={6}>
            <StatCard icon={<Mail style={{ width: 20, height: 20 }} />} label={t('email')}>
              {partner.email}
            </StatCard>
          </Col>
          <Col xs={24} sm={12} lg={6}>
            <StatCard icon={<Store style={{ width: 20, height: 20 }} />} label={t('type')}>
              {partner.type}
            </StatCard>
          </Col>
          <Col xs={24} sm={12} lg={6}>
            <StatCard icon={<ShieldCheck style={{ width: 20, height: 20 }} />} label={t('status')}>
              <Tag variant="filled" color={partner.active ? 'green' : 'red'}>
                {partner.active ? t('active') : t('inactive')}
              </Tag>
            </StatCard>
          </Col>
        </Row>

        <Card
          title={
            <Space orientation="vertical" size={2}>
              <Space size={8}>
                <Key style={{ width: 20, height: 20, color: 'var(--ant-color-primary-text)' }} />
                <Typography.Text strong>{t('apiCredentials')}</Typography.Text>
              </Space>
              <Typography.Text type="secondary" style={{ fontSize: 14, fontWeight: 400 }}>
                {t('apiCredentialsHint')}
              </Typography.Text>
            </Space>
          }
        >
          <Row gutter={[24, 24]}>
            <Col xs={24} lg={12}>
              <Space orientation="vertical" size={8} style={{ width: '100%' }}>
                <Typography.Text strong style={labelStyle}>{t('clientId')}</Typography.Text>
                <Flex align="center" gap={8} wrap>
                  <Typography.Text code style={{ display: 'block', padding: 12, borderRadius: 12, backgroundColor: 'var(--ant-color-fill-tertiary)', overflowWrap: 'anywhere', flex: '1 1 200px' }}>
                    {partner.clientId || 'N/A'}
                  </Typography.Text>
                  {partner.clientId && (
                    <Button
                      type="text"
                      shape="circle"
                      aria-label={
                        copiedClientId ? t('clientIdCopied') : t('copyClientId')
                      }
                      onClick={async () => {
                        try {
                          await navigator.clipboard.writeText(partner.clientId ?? '');
                          if (copiedClientIdTimerRef.current !== null) {
                            window.clearTimeout(copiedClientIdTimerRef.current);
                          }
                          setCopiedClientId(true);
                          copiedClientIdTimerRef.current = window.setTimeout(() => {
                            setCopiedClientId(false);
                            copiedClientIdTimerRef.current = null;
                          }, 1800);
                        } catch {
                          // clipboard unavailable: leave the visible value as the fallback
                        }
                      }}
                      icon={
                        copiedClientId ? (
                          <CheckCircle2
                            className="animate-seal-lock"
                            style={{ width: 18, height: 18 }}
                          />
                        ) : (
                          <Copy style={{ width: 18, height: 18 }} />
                        )
                      }
                    />
                  )}
                </Flex>
                <span className="sr-only" aria-live="polite">
                  {copiedClientId ? t('clientIdCopied') : ''}
                </span>
              </Space>
            </Col>
            <Col xs={24} lg={12}>
              <Space orientation="vertical" size={8} style={{ width: '100%' }}>
                <Typography.Text strong style={labelStyle}>{t('publicKey')}</Typography.Text>
                <Input.TextArea
                  aria-label={t('publicKey')}
                  readOnly
                  rows={4}
                  value={partner.publicKey || t('noPublicKey')}
                  style={{ backgroundColor: 'var(--ant-color-fill-tertiary)', fontFamily: 'ui-monospace, monospace' }}
                />
              </Space>
            </Col>
          </Row>
        </Card>
      </Space>
    </DashboardLayout>
  );
}
