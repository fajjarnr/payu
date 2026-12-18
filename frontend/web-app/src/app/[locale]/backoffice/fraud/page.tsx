'use client';
import { useTranslations } from 'next-intl';

import { useMemo, useState, type ReactNode } from 'react';
import { flushSync } from 'react-dom';
import { createLocaleHref } from '@/lib/navigation';
import { withViewTransition } from '@/lib/motion';
import { useQuery } from '@tanstack/react-query';
import { BackofficeService, FraudCaseStatus, FraudRiskLevel } from '@/services';
import type { FraudCaseResponse } from '@/services';
import { formatCurrency } from '@/lib/currency';
import { Search, ChevronLeft, ChevronRight, Eye, AlertTriangle, Shield, BarChart3 } from '@/components/icons';
import { Alert, Button, Card, Col, Divider, Empty, Flex, Input, Progress, Row, Select, Space, Table, Tag, Typography } from 'antd';
import type { TableColumnsType } from 'antd';
import PageHeader from '@/components/PageHeader';
import StatCards from '../_components/StatCards';
import PanelTitle from '../_components/PanelTitle';

function highlightMatch(text: string, query: string): ReactNode {
 const term = query.trim();
 if (!term) return text;
 const index = text.toLowerCase().indexOf(term.toLowerCase());
 if (index < 0) return text;
 return (
  <>
   {text.slice(0, index)}
   <mark
    style={{
     background: 'var(--ant-color-primary-bg)',
     color: 'var(--ant-color-primary-text)',
     padding: 0,
    }}
   >
    {text.slice(index, index + term.length)}
   </mark>
   {text.slice(index + term.length)}
  </>
 );
}

 export default function FraudCasesPage() {
 const t = useTranslations('backoffice');
 const [status, setStatus] = useState<string>('');
 const [riskLevel, setRiskLevel] = useState<string>('');
 const [page, setPage] = useState(0);
 const [search, setSearch] = useState('');

  const { data: rawCases, isLoading, isError } = useQuery({
   queryKey: ['fraud-cases', status, riskLevel, page],
   queryFn: () => BackofficeService.getFraudCases(status || undefined, riskLevel || undefined, page),
  });
  const cases = useMemo(
   () => (Array.isArray(rawCases) ? rawCases : []),
   [rawCases],
  );
  const changePage = (next: number) =>
    withViewTransition(() => flushSync(() => setPage(next)));
  const filteredCases = useMemo(() => {
   const term = search.trim().toLowerCase();
   if (!term) return cases;
   return cases.filter((c) =>
    [
     c.id,
     c.userId,
     c.accountNumber,
     c.transactionId,
     c.fraudType,
     c.description,
     c.riskLevel,
     c.status,
    ].some((value) => (value ?? '').toLowerCase().includes(term)),
   );
  }, [cases, search]);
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
    { key: 'type', title: 'Tipe Kecurangan', render: (_, c) => <Typography.Text strong>{highlightMatch(c.fraudType, search)}</Typography.Text> },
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
        <Button href={createLocaleHref(`/backoffice/fraud/${c.id}`)} type="text" size="small" icon={<Eye style={{ fontSize: 16 }} />} aria-label={`Detail kasus ${c.id}`}>
          Detail
        </Button>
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
        className="animate-receipt-unfold"
        type="error"
        showIcon
        title={`${criticalCount} alert kritis`}
        description="Membutuhkan keputusan operator."
      />
    ) : null}

    <Card style={{ borderRadius: 24 }}>
      <Flex gap={16} wrap>
        <Input
          aria-label="Cari kasus"
          placeholder="Cari kasus..."
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          allowClear
          prefix={<Search style={{ fontSize: 16, color: 'var(--ant-color-text-secondary)' }} />}
          style={{ flex: 1, minWidth: 200 }}
        />
        <Select
          aria-label="Filter tingkat risiko"
          value={riskLevel || undefined}
          placeholder="Semua Risiko"
          onChange={(value: string) =>
            withViewTransition(() => flushSync(() => setRiskLevel(value ?? '')))
          }
          style={{ minWidth: 176 }}
          options={[{ value: '', label: 'Semua Risiko' }, ...Object.values(FraudRiskLevel).map((s) => ({ value: s, label: s }))]}
        />
        <Select
          aria-label="Filter status"
          value={status || undefined}
          placeholder="Semua Status"
          onChange={(value: string) =>
            withViewTransition(() => flushSync(() => setStatus(value ?? '')))
          }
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
      <div style={{ viewTransitionName: 'fraud-cases-list' }}>
      <Table<FraudCaseResponse>
        scroll={{ x: "max-content" }}
        columns={columns}
        dataSource={filteredCases}
        rowKey="id"
        rowClassName={() => 'payu-participant-row'}
        pagination={false}
        loading={isLoading}
        locale={{ emptyText: isError ? 'Akses ditolak, hubungi administrator' : 'Tidak ada kasus ditemukan' }}
      />
      </div>
      <Divider style={{ margin: 0 }} />
      <Flex align="center" justify="space-between" style={{ padding: '24px 32px' }}>
        <Button
          onClick={() => changePage(Math.max(0, page - 1))}
          disabled={page === 0}
          icon={<ChevronLeft style={{ fontSize: 16 }} />}
        >
          Sebelumnya
        </Button>
        <Typography.Text aria-live="polite" type="secondary" strong style={{ fontSize: 12, letterSpacing: '0.1em', textTransform: 'uppercase' }}>
          {search.trim() ? `${filteredCases.length} dari ${cases.length} kasus` : `Halaman ${page + 1}`}
        </Typography.Text>
        <Button
          onClick={() => changePage(page + 1)}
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
                    className="payu-goal-progress"
                    percent={Math.round((count / cases.length) * 100)}
                    showInfo={false}
                    size="small"
                    strokeColor={color}
                    railColor={background}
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
