'use client';
import { useTranslations } from 'next-intl';

import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { BackofficeService, FraudCaseStatus, FraudRiskLevel } from '@/services';
import type { FraudCaseResponse } from '@/services';
import { Link } from '@/lib/navigation';
import { formatCurrency } from '@/lib/currency';
import { Search, ChevronLeft, ChevronRight, Eye, AlertTriangle, Shield, BarChart3 } from '@/components/icons';
import { Alert, Button, Card, Col, Divider, Empty, Flex, Input, Progress, Row, Select, Space, Table, Tag, Typography } from 'antd';
import type { TableColumnsType } from 'antd';
import PageHeader from '@/components/PageHeader';
import StatCards from '../_components/StatCards';
import PanelTitle from '../_components/PanelTitle';

 export default function FraudCasesPage() {
 const t = useTranslations('backoffice');
 const [status, setStatus] = useState<string>('');
 const [riskLevel, setRiskLevel] = useState<string>('');
 const [page, setPage] = useState(0);

  const { data: rawCases, isLoading, isError } = useQuery({
   queryKey: ['fraud-cases', status, riskLevel, page],
   queryFn: () => BackofficeService.getFraudCases(status || undefined, riskLevel || undefined, page),
  });
  const cases = Array.isArray(rawCases) ? rawCases : [];
  const criticalCount = cases.filter((c) => c.riskLevel === FraudRiskLevel.CRITICAL).length;
  const highCount = cases.filter((c) => c.riskLevel === FraudRiskLevel.HIGH).length;
  const openCount = cases.filter((c) => c.status === FraudCaseStatus.OPEN).length;
  const mediumCount = cases.filter((c) => c.riskLevel === FraudRiskLevel.MEDIUM).length;
  const lowCount = cases.filter((c) => c.riskLevel === FraudRiskLevel.LOW).length;
  const columns: TableColumnsType<FraudCaseResponse> = [
    {
      key: 'risk',
      title: 'Risiko',
      render: (_, c) => (
        <Tag color={c.riskLevel === FraudRiskLevel.CRITICAL ? 'red' : c.riskLevel === FraudRiskLevel.HIGH ? 'orange' : c.riskLevel === FraudRiskLevel.MEDIUM ? 'gold' : 'green'}>
          {c.riskLevel}
        </Tag>
      ),
    },
    { key: 'type', title: 'Tipe Kecurangan', render: (_, c) => <Typography.Text strong>{c.fraudType}</Typography.Text> },
    { key: 'amount', title: 'Jumlah', render: (_, c) => <Typography.Text strong style={{ fontVariantNumeric: 'tabular-nums' }}>{formatCurrency(c.amount, { locale: 'id-ID' })}</Typography.Text> },
    {
      key: 'status',
      title: 'Status',
      render: (_, c) => <Tag>{c.status}</Tag>,
    },
    {
      key: 'date',
      title: 'Tanggal',
      render: (_, c) => (
        <Typography.Text type="secondary" strong style={{ fontSize: 12 }}>
          {new Date(c.createdAt).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })}
        </Typography.Text>
      ),
    },
    {
      key: 'actions',
      title: 'Aksi',
      align: 'right',
      render: (_, c) => (
        <Link href={`/backoffice/fraud/${c.id}`}>
          <Button type="text" size="small" icon={<Eye style={{ fontSize: 16 }} />} aria-label={`Detail kasus ${c.id}`}>
            Detail
          </Button>
        </Link>
      ),
    },
  ];

 return (
  <Space orientation="vertical" size={24} style={{ width: '100%' }}>
    <PageHeader
      title="Fraud Monitoring"
      subtitle="Deteksi dan tangani aktivitas mencurigakan."
      actions={<Tag color="red">{t('fraud.severityCritical')}: {isLoading ? '…' : criticalCount}</Tag>}
    />

    <StatCards
      stats={[
        { label: 'Alert terbuka', value: isLoading ? '…' : String(openCount), foot: `${criticalCount} kritis`, icon: AlertTriangle, tone: 'warn' },
        { label: 'Risiko tinggi', value: isLoading ? '…' : String(highCount), foot: 'Perlu investigasi', icon: Shield, tone: 'danger' },
        { label: 'Total alert', value: isLoading ? '…' : String(cases.length), foot: 'Halaman ini', icon: Eye },
        { label: 'Halaman', value: String(page + 1), foot: 'Navigasi antrean', icon: BarChart3 },
      ]}
    />

    {criticalCount > 0 ? (
      <Alert
        type="error"
        showIcon
        message={`${criticalCount} alert kritis`}
        description="Membutuhkan keputusan operator."
      />
    ) : null}

    <Card style={{ borderRadius: 24 }}>
      <Flex gap={16} wrap>
        <Input
          aria-label="Cari kasus"
          placeholder="Cari kasus..."
          prefix={<Search style={{ fontSize: 16, color: 'var(--ant-color-text-secondary)' }} />}
          style={{ flex: 1, minWidth: 200 }}
        />
        <Select
          aria-label="Filter tingkat risiko"
          value={riskLevel || undefined}
          placeholder="Semua Risiko"
          onChange={(value: string) => setRiskLevel(value ?? '')}
          style={{ minWidth: 176 }}
          options={[{ value: '', label: 'Semua Risiko' }, ...Object.values(FraudRiskLevel).map((s) => ({ value: s, label: s }))]}
        />
        <Select
          aria-label="Filter status"
          value={status || undefined}
          placeholder="Semua Status"
          onChange={(value: string) => setStatus(value ?? '')}
          style={{ minWidth: 176 }}
          options={[{ value: '', label: 'Semua Status' }, ...Object.values(FraudCaseStatus).map((s) => ({ value: s, label: s }))]}
        />
      </Flex>
    </Card>

    <Row gutter={[16, 16]}>
    <Col xs={24} xl={16}>
    <Card
      title={<PanelTitle title="Alert terbaru" subtitle="Skor risiko dari mesin fraud" />}
      style={{ borderRadius: 24, height: '100%' }}
      styles={{ body: { padding: 0, overflow: 'hidden' } }}
    >
      <Table<FraudCaseResponse>
        scroll={{ x: "max-content" }}
        columns={columns}
        dataSource={cases}
        rowKey="id"
        pagination={false}
        loading={isLoading}
        locale={{ emptyText: isError ? 'Akses ditolak — hubungi administrator' : 'Tidak ada kasus ditemukan' }}
      />
      <Divider style={{ margin: 0 }} />
      <Flex align="center" justify="space-between" style={{ padding: '24px 32px' }}>
        <Button
          onClick={() => setPage(p => Math.max(0, p - 1))}
          disabled={page === 0}
          icon={<ChevronLeft style={{ fontSize: 16 }} />}
        >
          Sebelumnya
        </Button>
        <Typography.Text type="secondary" strong style={{ fontSize: 12, letterSpacing: '0.1em', textTransform: 'uppercase' }}>Halaman {page + 1}</Typography.Text>
        <Button
          onClick={() => setPage(p => p + 1)}
          disabled={cases.length < 20}
        >
          Selanjutnya <ChevronRight style={{ fontSize: 16 }} />
        </Button>
      </Flex>
    </Card>
    </Col>
    <Col xs={24} xl={8}>
      <Flex vertical gap={16} style={{ height: '100%' }}>
        <Card
          title={<PanelTitle title={t('fraud.scoreDistributionTitle')} />}
          style={{ borderRadius: 24 }}
        >
          {cases.length === 0 ? (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={t('fraud.alertsEmpty')}
            />
          ) : (
            <Flex vertical gap={12}>
              {[
                { label: t('fraud.severityLow'), count: lowCount, color: 'var(--ant-color-success)', background: 'var(--ant-color-success-bg)' },
                { label: t('fraud.severityMedium'), count: mediumCount, color: 'var(--ant-color-warning)', background: 'var(--ant-color-warning-bg)' },
                { label: t('fraud.severityHigh'), count: highCount, color: 'var(--ant-color-error)', background: 'var(--ant-color-error-bg)' },
                { label: t('fraud.severityCritical'), count: criticalCount, color: 'var(--ant-color-error)', background: 'var(--ant-color-error-bg)' },
              ].map(({ label, count, color, background }) => (
                <Flex key={label} align="center" gap={12}>
                  <Typography.Text style={{ fontSize: 13, minWidth: 56 }}>
                    {label}
                  </Typography.Text>
                  <Progress
                    percent={Math.round((count / cases.length) * 100)}
                    showInfo={false}
                    size="small"
                    strokeColor={color}
                    trailColor={background}
                    style={{ flex: 1, minWidth: 0 }}
                  />
                  <Typography.Text strong style={{ fontSize: 13, fontVariantNumeric: 'tabular-nums' }}>
                    {count}
                  </Typography.Text>
                </Flex>
              ))}
            </Flex>
          )}
        </Card>
        <Card
          title={<PanelTitle title={t('fraud.topRulesTitle')} />}
          style={{ borderRadius: 24 }}
        >
          <Empty
            image={Empty.PRESENTED_IMAGE_SIMPLE}
            description={t('fraud.ruleStatsEmpty')}
          />
        </Card>
      </Flex>
    </Col>
    </Row>
  </Space>
 );
}
