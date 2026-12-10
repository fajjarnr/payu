'use client';
import { useTranslations } from 'next-intl';

import { Link } from '@/lib/navigation';
import { useQuery } from '@tanstack/react-query';
import { Users, AlertTriangle, Headphones, FileText, ClipboardCheck, ArrowUpRight, Gift, Store, TrendingUp, RefreshCw } from '@/components/icons';
import { BackofficeService, BackofficeKycStatus, FraudCaseStatus, CustomerCaseStatus } from '@/services';
import { Button, Card, Col, Empty, Row, Space, Typography } from 'antd';
import PageHeader from '@/components/PageHeader';
import StatCards from './_components/StatCards';
import PanelTitle from './_components/PanelTitle';
import type { CSSProperties } from 'react';

const tileStyle: CSSProperties = {
  width: 40,
  height: 40,
  borderRadius: 12,
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
};

export default function BackofficeDashboard() {
  const t = useTranslations('backoffice');
  const { data: kyc, refetch: refetchKyc } = useQuery({
    queryKey: ['kyc-reviews', 'PENDING', 0],
    queryFn: () => BackofficeService.getKycReviews(BackofficeKycStatus.PENDING, 0),
  });
  const { data: fraud, refetch: refetchFraud } = useQuery({
    queryKey: ['fraud-cases', 'OPEN', 0],
    queryFn: () => BackofficeService.getFraudCases(FraudCaseStatus.OPEN, undefined, 0),
  });
  const { data: tickets, refetch: refetchTickets } = useQuery({
    queryKey: ['customer-cases', 'OPEN', 0],
    queryFn: () => BackofficeService.getCustomerCases(CustomerCaseStatus.OPEN, undefined, 0),
  });
  const kycCount = Array.isArray(kyc) ? kyc.length : 0;
  const fraudCount = Array.isArray(fraud) ? fraud.length : 0;
  const ticketCount = Array.isArray(tickets) ? tickets.length : 0;

  const quickLinks = [
    { name: 'KYC Reviews', description: 'Verifikasi identitas nasabah baru.', href: '/backoffice/kyc', icon: Users },
    { name: 'Fraud Monitoring', description: 'Selidiki aktivitas mencurigakan.', href: '/backoffice/fraud', icon: AlertTriangle },
    { name: 'Customer Service', description: 'Kelola tiket dan pertanyaan nasabah.', href: '/backoffice/customers', icon: Headphones },
    { name: 'CMS Content', description: 'Kelola banner dan konten dinamis.', href: '/backoffice/cms', icon: FileText },
    { name: 'Compliance Audit', description: 'Tinjau jejak audit dan kepatuhan.', href: '/backoffice/compliance', icon: ClipboardCheck },
    { name: 'Campaigns', description: 'Rencanakan dan ukur kampanye.', href: '/backoffice/campaigns', icon: Gift },
    { name: 'Partners', description: 'Kelola mitra dan integrasi.', href: '/backoffice/partners', icon: Store },
    { name: 'FX Rates', description: 'Kelola kurs dan spread valas.', href: '/backoffice/fx-rates', icon: TrendingUp },
  ];

  return (
    <Space orientation="vertical" size={24} style={{ width: '100%', paddingBottom: 48 }}>
      <PageHeader
        title="Command Center"
        subtitle="Pantau operasional PayU secara real-time."
        actions={
          <Space size={12} wrap>
            <Button
              size="small"
              icon={<RefreshCw style={{ fontSize: 16 }} />}
              onClick={() => {
                refetchKyc();
                refetchFraud();
                refetchTickets();
              }}
            >
              Refresh
            </Button>
            <Link href="/backoffice/kyc">
              <Button size="small" type="primary" icon={<Users style={{ fontSize: 16 }} />}>
                Review KYC
              </Button>
            </Link>
          </Space>
        }
      />

      <StatCards
        stats={[
          { label: 'KYC tertunda', value: String(kycCount), foot: 'Antrean review', icon: Users, tone: 'warn' },
          { label: 'Fraud terbuka', value: String(fraudCount), foot: 'Perlu investigasi', icon: AlertTriangle, tone: 'danger' },
          { label: 'Tiket terbuka', value: String(ticketCount), foot: 'Antrean CS', icon: Headphones },
          { label: 'Perlu perhatian', value: String(kycCount + fraudCount + ticketCount), foot: `${kycCount} KYC · ${fraudCount} fraud`, icon: ClipboardCheck },
        ]}
      />

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={16}>
          <Card
            style={{ borderRadius: 24, height: '100%' }}
            title={<PanelTitle title={t('dashboard.transactionVolumeTitle')} subtitle={t('dashboard.last7Days')} />}
          >
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={t('dashboard.transactionVolumeEmpty')}
            />
          </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card
            style={{ borderRadius: 24, height: '100%' }}
            title={<PanelTitle title={t('dashboard.serviceHealthTitle')} />}
          >
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={t('dashboard.serviceHealthEmpty')}
            />
          </Card>
        </Col>
      </Row>

      <Card title={<PanelTitle title="Akses cepat" />} style={{ borderRadius: 24 }}>
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(auto-fit, minmax(min(100%, 220px), 1fr))',
            gap: 12,
          }}
        >
          {quickLinks.map((link) => (
            <Link
              key={link.href}
              href={link.href}
              className="payu-focus-ring"
              style={{
                display: 'flex',
                flexDirection: 'column',
                gap: 14,
                padding: 16,
                minHeight: 132,
                borderRadius: 16,
                border: '1px solid var(--ant-color-border-secondary)',
                background: 'var(--ant-color-bg-container)',
                textDecoration: 'none',
              }}
            >
              <div
                style={{
                  ...tileStyle,
                  background: 'var(--ant-color-primary-bg)',
                  color: 'var(--ant-color-primary-text)',
                }}
              >
                <link.icon style={{ fontSize: 20 }} />
              </div>
              <div style={{ minWidth: 0 }}>
                <Typography.Text strong style={{ display: 'block', fontSize: 15 }}>
                  {link.name}
                </Typography.Text>
                <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                  {link.description}
                </Typography.Text>
              </div>
              <ArrowUpRight
                style={{
                  fontSize: 16,
                  color: 'var(--ant-color-text-secondary)',
                  alignSelf: 'flex-end',
                  marginTop: 'auto',
                }}
              />
            </Link>
          ))}
        </div>
      </Card>

      <Card
        title={<PanelTitle title={t('dashboard.todayActivityTitle')} subtitle={t('dashboard.todayActivitySub')} />}
        extra={
          <Link href="/backoffice/compliance">
            <Button type="link" size="small">{t('dashboard.auditLogTitle')}</Button>
          </Link>
        }
        style={{ borderRadius: 24 }}
      >
        <Empty
          image={Empty.PRESENTED_IMAGE_SIMPLE}
          description={t('dashboard.todayActivityEmpty')}
        />
      </Card>
    </Space>
  );
}
