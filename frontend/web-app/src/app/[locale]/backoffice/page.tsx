'use client';

import { Link } from '@/lib/navigation';
import { useQuery } from '@tanstack/react-query';
import { Users, AlertTriangle, Headphones, FileText, ClipboardCheck, ArrowUpRight } from '@/components/icons';
import { BackofficeService, BackofficeKycStatus, FraudCaseStatus, CustomerCaseStatus } from '@/services';
import { Space, Typography } from 'antd';
import PageHeader from '@/components/PageHeader';
import StatCards from './_components/StatCards';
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
  const { data: kyc } = useQuery({
    queryKey: ['kyc-reviews', 'PENDING', 0],
    queryFn: () => BackofficeService.getKycReviews(BackofficeKycStatus.PENDING, 0),
  });
  const { data: fraud } = useQuery({
    queryKey: ['fraud-cases', 'OPEN', 0],
    queryFn: () => BackofficeService.getFraudCases(FraudCaseStatus.OPEN, undefined, 0),
  });
  const { data: tickets } = useQuery({
    queryKey: ['customer-cases', 'OPEN', 0],
    queryFn: () => BackofficeService.getCustomerCases(CustomerCaseStatus.OPEN, undefined, 0),
  });
  const kycCount = Array.isArray(kyc) ? kyc.length : 0;
  const fraudCount = Array.isArray(fraud) ? fraud.length : 0;
  const ticketCount = Array.isArray(tickets) ? tickets.length : 0;

  const quickLinks = [
    { name: 'KYC Reviews', description: 'Review pending customer verifications', href: '/backoffice/kyc', icon: Users },
    { name: 'Fraud Monitoring', description: 'Investigate suspicious activities', href: '/backoffice/fraud', icon: AlertTriangle },
    { name: 'Customer Ops', description: 'Manage support cases and inquiries', href: '/backoffice/customers', icon: Headphones },
    { name: 'CMS Content', description: 'Manage banners and dynamic content', href: '/backoffice/cms', icon: FileText },
    { name: 'Audit Logs', description: 'Review system changes and audits', href: '/backoffice/compliance', icon: ClipboardCheck },
  ];

  return (
    <Space orientation="vertical" size={24} style={{ width: '100%', paddingBottom: 48 }}>
      <PageHeader
        title="Command Center"
        subtitle="Pantau operasional PayU secara real-time."
        actions={
          <Link href="/backoffice/compliance" style={{ fontWeight: 600 }}>
            Audit log
          </Link>
        }
      />

      <StatCards
        stats={[
          { label: 'KYC tertunda', value: String(kycCount), foot: 'Antrean review', icon: Users, tone: 'warn' },
          { label: 'Fraud terbuka', value: String(fraudCount), foot: 'Perlu investigasi', icon: AlertTriangle, tone: 'danger' },
          { label: 'Tiket terbuka', value: String(ticketCount), foot: 'Antrean CS', icon: Headphones },
          { label: 'Perlu perhatian', value: String(kycCount + fraudCount + ticketCount), foot: 'Total antrean', icon: ClipboardCheck },
        ]}
      />

      <div>
        <Typography.Title level={3} style={{ margin: '0 0 12px' }}>
          Akses cepat
        </Typography.Title>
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
      </div>
    </Space>
  );
}
