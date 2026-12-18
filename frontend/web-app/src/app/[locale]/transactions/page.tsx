'use client';

import React, { useEffect, useState } from 'react';
import { flushSync } from 'react-dom';
import { withViewTransition } from '@/lib/motion';
import { createLocaleHref } from '@/lib/navigation';
import type { ReactNode } from 'react';
import { useTranslations } from 'next-intl';
import DashboardLayout from '@/components/DashboardLayout';
import PageHeader from '@/components/PageHeader';
import { useAuthStore } from '@/stores';
import { useTransactions, useCancelTransaction, useUserMetrics } from '@/hooks';
import {
  ArrowLeftRight,
  ArrowUpRight,
  ArrowDownLeft,
  Clock,
  CheckCircle2,
  XCircle,
  AlertCircle,
  MoreHorizontal,
  X,
  RotateCcw,
  Filter,
  Download,
  Search,
  Copy,
  Eye,
} from '@/components/icons';
import { Button, Card, Col, Divider, Dropdown, Input, Modal, Row, Segmented, Skeleton, Space, Table, Tag, Typography, theme } from 'antd';
import type { TableColumnsType } from 'antd';
import { notify as toast } from '@/lib/notify';
import { addCurrency, formatCurrency } from '@/lib/currency';
import type { Transaction, TransactionFilters, TransactionStatus, TransactionType } from '@/types';

const statusConfig: Record<string, { labelKey: string; color: string; icon: typeof Clock }> = {
  PENDING: { labelKey: 'statusPending', color: 'warning', icon: Clock },
  VALIDATING: { labelKey: 'statusValidating', color: 'warning', icon: Clock },
  PROCESSING: { labelKey: 'statusProcessing', color: 'processing', icon: RotateCcw },
  COMPLETED: { labelKey: 'statusCompleted', color: 'success', icon: CheckCircle2 },
  FAILED: { labelKey: 'statusFailed', color: 'error', icon: XCircle },
  CANCELLED: { labelKey: 'statusCancelled', color: 'default', icon: X },
  // RELAY-014: enum gained these (ADR-0028/0030) — missing entries crashed the
  // whole page (reading 'icon' of undefined) on any held/step-up row.
  PENDING_COMPLIANCE_REVIEW: { labelKey: 'statusComplianceReview', color: 'warning', icon: AlertCircle },
  PENDING_STEP_UP: { labelKey: 'statusStepUp', color: 'warning', icon: AlertCircle },
};

const typeConfig: Record<string, { labelKey: string; icon: typeof ArrowLeftRight }> = {
  INTERNAL_TRANSFER: { labelKey: 'typeTransfer', icon: ArrowLeftRight },
  BIFAST_TRANSFER: { labelKey: 'typeBiFast', icon: ArrowUpRight },
  SKN_TRANSFER: { labelKey: 'typeSkn', icon: ArrowUpRight },
  RTGS_TRANSFER: { labelKey: 'typeRtgs', icon: ArrowUpRight },
  QRIS_PAYMENT: { labelKey: 'typeQris', icon: ArrowUpRight },
  BILL_PAYMENT: { labelKey: 'typeBillPayment', icon: ArrowUpRight },
  TOP_UP: { labelKey: 'typeTopUp', icon: ArrowDownLeft },
};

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

// Helper to check if transaction is a credit (income) for current account
const isCreditType = (type: string, t?: Transaction, currentAccountId?: string | null): boolean => {
  if (type === 'TOP_UP') return true;
  if (t && currentAccountId && t.recipientAccountId === currentAccountId) return true;
  return false;
};

interface StatCardProps {
  label: string;
  value: React.ReactNode;
  icon: React.ComponentType<{ style?: React.CSSProperties }>;
  tone?: 'default' | 'danger' | 'info';
  foot?: React.ReactNode;
}

function StatCard({ label, value, icon: Icon, tone = 'default', foot }: StatCardProps) {
  const { token } = theme.useToken();
  const toneStyle = {
    default: {
      backgroundColor: token.colorPrimaryBg,
      borderColor: token.colorPrimaryBorder,
      color: token.colorPrimaryText,
    },
    danger: {
      backgroundColor: token.colorErrorBg,
      borderColor: token.colorErrorBorder,
      color: token.colorError,
    },
    info: {
      backgroundColor: token.colorInfoBg,
      borderColor: token.colorInfoBorder,
      color: token.colorPrimaryText,
    },
  }[tone];

  return (
    <Card styles={{ body: { padding: 20, height: '100%' } }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
        <Typography.Text type="secondary" style={{ fontSize: 13, fontWeight: 500 }}>
          {label}
        </Typography.Text>
        <div
          aria-hidden="true"
          style={{
            width: 40,
            height: 40,
            flex: 'none',
            borderRadius: 12,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            border: '1px solid',
            ...toneStyle,
          }}
        >
          <Icon style={{ width: 20, height: 20 }} />
        </div>
      </div>
      <Typography.Title
        level={2}
        key={typeof value === 'string' ? value : undefined}
        className="animate-amount-settle"
        style={{ margin: '12px 0 0', fontVariantNumeric: 'tabular-nums', letterSpacing: '-0.02em' }}
      >
        {value}
      </Typography.Title>
      {foot ? (
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          {foot}
        </Typography.Text>
      ) : null}
    </Card>
  );
}

export default function TransactionsPage() {
  const t = useTranslations('transactions');
  const { token } = theme.useToken();
  const accountId = useAuthStore((state) => state.accountId);
  const [page, setPage] = useState(0);
  const [selectedTransaction, setSelectedTransaction] = useState<Transaction | null>(null);
  const [detailTransaction, setDetailTransaction] = useState<Transaction | null>(null);
  const [copiedReference, setCopiedReference] = useState<string | null>(null);
  const [isCancelDialogOpen, setIsCancelDialogOpen] = useState(false);
  const [filters, setFilters] = useState<TransactionFilters>({});
  const bcp47Locale = 'id-ID'; // Single-locale app (Indonesian only)

  const { data: transactions, isLoading } = useTransactions(accountId || undefined, page, 20, filters);
  const { data: metrics } = useUserMetrics(accountId || undefined);
  const [direction, setDirection] = useState<'all' | 'in' | 'out'>('all');
  const [search, setSearch] = useState('');
  const cancelTransaction = useCancelTransaction();

  useEffect(() => {
    const applyUrlQuery = () => {
      const query = new URLSearchParams(window.location.search).get('q') ?? '';
      setSearch(query);
    };
    const frame = requestAnimationFrame(applyUrlQuery);
    const onInPageSearch = (event: Event) => {
      const detail = (event as CustomEvent<unknown>).detail;
      if (typeof detail === 'string') setSearch(detail);
    };
    window.addEventListener('payu:transactions-search', onInPageSearch);
    window.addEventListener('popstate', applyUrlQuery);
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener('payu:transactions-search', onInPageSearch);
      window.removeEventListener('popstate', applyUrlQuery);
    };
  }, []);

  // Compute stats from actual transaction data
  const totalIn = transactions?.filter((t: Transaction) => isCreditType(t.type, t, accountId)).reduce((sum: string, t: Transaction) => addCurrency(sum, t.amount), '0') ?? '0';
  const totalOut = transactions?.filter((t: Transaction) => !isCreditType(t.type, t, accountId)).reduce((sum: string, t: Transaction) => addCurrency(sum, t.amount), '0') ?? '0';
  const pendingCount = transactions?.filter((t: Transaction) => t.status === 'PENDING' || t.status === 'PROCESSING').length ?? 0;
  const visibleTransactions = (transactions ?? []).filter((transaction: Transaction) => {
    const credit = isCreditType(transaction.type, transaction, accountId);
    if (direction === 'in' && !credit) return false;
    if (direction === 'out' && credit) return false;
    if (!search.trim()) return true;
    const haystack = `${transaction.description} ${transaction.referenceNumber} ${transaction.type}`.toLowerCase();
    return haystack.includes(search.trim().toLowerCase());
  });

  const applyFilters = (next: TransactionFilters) => {
    withViewTransition(() => flushSync(() => setFilters(next)));
  };

  const changePage = (next: number) => {
    withViewTransition(() => flushSync(() => setPage(next)));
  };

  const handleCancelClick = (transaction: Transaction) => {
    withViewTransition(() =>
      flushSync(() => {
        setSelectedTransaction(transaction);
        setIsCancelDialogOpen(true);
      }),
    );
  };

  const closeCancelDialog = () =>
    withViewTransition(() =>
      flushSync(() => {
        setIsCancelDialogOpen(false);
        setSelectedTransaction(null);
      }),
    );

  const openDetail = (transaction: Transaction) =>
    withViewTransition(() => flushSync(() => setDetailTransaction(transaction)));

  const closeDetail = () =>
    withViewTransition(() => flushSync(() => setDetailTransaction(null)));

  const cancelFromDetail = (transaction: Transaction) => {
    withViewTransition(() =>
      flushSync(() => {
        setDetailTransaction(null);
        setSelectedTransaction(transaction);
        setIsCancelDialogOpen(true);
      }),
    );
  };

  const copyReference = async (reference: string) => {
    try {
      await navigator.clipboard.writeText(reference);
      withViewTransition(() => flushSync(() => setCopiedReference(reference)));
      toast.success(t('referenceCopied'));
      window.setTimeout(
        () => setCopiedReference((current) => (current === reference ? null : current)),
        1800,
      );
    } catch {
      // Clipboard unavailable: reference stays visible for manual copy.
    }
  };

  const handleConfirmCancel = async () => {
    if (!selectedTransaction) return;

    try {
      await cancelTransaction.mutateAsync(selectedTransaction.id);
      toast.success(t('cancelSuccess'));
      withViewTransition(() =>
        flushSync(() => {
          setIsCancelDialogOpen(false);
          setSelectedTransaction(null);
        }),
      );
    } catch {
      toast.error(t('cancelError'));
    }
  };

  const formatAmount = (amount: string, currency: string) => {
    return formatCurrency(amount, { symbol: currency === 'IDR' ? 'Rp' : currency || 'Rp', locale: bcp47Locale });
  };

  const formatDate = (dateString: string) => {
    return new Date(dateString).toLocaleDateString(bcp47Locale, {
      day: '2-digit',
      month: 'short',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  };

  const canCancel = (status: string) => {
    return status === 'PENDING' || status === 'PROCESSING';
  };

  const columns: TableColumnsType<Transaction> = [
    {
      key: 'transaction',
      title: t('transaction'),
      render: (_, transaction) => {
        const type = typeConfig[transaction.type] || typeConfig.INTERNAL_TRANSFER;
        const TypeIcon = type.icon;
        const credit = isCreditType(transaction.type, transaction, accountId);
        return (
          <Space size={12}>
            <div style={{
              width: 40,
              height: 40,
              borderRadius: 12,
              flexShrink: 0,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              border: '1px solid',
              ...(credit
                ? { backgroundColor: token.colorPrimaryBg, borderColor: token.colorPrimaryBorder }
                : { backgroundColor: token.colorFillTertiary, borderColor: token.colorBorderSecondary }
              )
            }}>
              <TypeIcon style={{ width: 20, height: 20, color: credit ? token.colorPrimaryText : token.colorTextTertiary }} />
            </div>
            <div style={{ minWidth: 0 }}>
              <Typography.Text strong ellipsis={{ tooltip: transaction.description }} style={{ display: 'block', maxWidth: 220 }}>
                {highlightMatch(transaction.description, search)}
              </Typography.Text>
              <Typography.Text type="secondary" className="font-mono text-xs">
                {highlightMatch(transaction.referenceNumber, search)}
              </Typography.Text>
            </div>
          </Space>
        );
      },
    },
    {
      key: 'date',
      title: t('date'),
      render: (_, transaction) => (
        <Typography.Text type="secondary">{formatDate(transaction.createdAt)}</Typography.Text>
      ),
    },
    {
      key: 'method',
      title: t('method'),
      render: (_, transaction) => {
        const type = typeConfig[transaction.type] || typeConfig.INTERNAL_TRANSFER;
        return <Tag>{t(type.labelKey)}</Tag>;
      },
    },
    {
      key: 'status',
      title: t('status'),
      align: 'center',
      render: (_, transaction) => {
        const status = statusConfig[transaction.status];
        const StatusIcon = status.icon;
        return (
          <Tag variant="filled" color={status.color} className="font-semibold text-xs">
            <StatusIcon style={{ width: 12, height: 12, marginRight: 4 }} />
            {t(status.labelKey)}
          </Tag>
        );
      },
    },
    {
      key: 'amount',
      title: t('nominal'),
      align: 'right',
      render: (_, transaction) => {
        const credit = isCreditType(transaction.type, transaction, accountId);
        return (
          <Typography.Text strong className="tabular-nums" type={credit ? undefined : 'secondary'}>
            {credit ? '+' : '-'}{formatAmount(transaction.amount, transaction.currency)}
          </Typography.Text>
        );
      },
    },
    {
      key: 'actions',
      // The actions column holds icon buttons with their own labels.
      title: <span className="sr-only">{t('columnActions')}</span>,
      align: 'right',
      render: (_, transaction) => (
        <Dropdown
          trigger={['click']}
          placement="bottomRight"
          menu={{
            items: [
              { key: 'detail', label: t('viewDetails'), onClick: () => openDetail(transaction) },
              ...(canCancel(transaction.status)
                ? [{ key: 'cancel', danger: true, label: t('cancelTransaction'), onClick: () => handleCancelClick(transaction) }]
                : []),
            ],
          }}
        >
          <Button type="text" shape="circle" style={{ minWidth: 44, minHeight: 44, borderRadius: 12 }} icon={<MoreHorizontal style={{ width: 16, height: 16 }} />} aria-label={`${t('transactionOptionsAria')}${transaction.description ? ` ${transaction.description}` : ''}`} />
        </Dropdown>
      ),
    },
  ];

  return (
    <DashboardLayout>
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        {/* Header */}
        <PageHeader
          title={t('transactionHistory')}
          subtitle={t('pageSubtitle')}
          actions={
            <Space size={8} wrap>
              <Button type="text" size="small" href={createLocaleHref("/statements")} icon={<Download style={{ width: 16, height: 16 }} />}>
                {t('export')}
              </Button>
              {(filters.status || filters.type) && (
                <Button
                  type="text"
                  size="small"
                  onClick={() => applyFilters({})}
                  className="text-xs font-semibold"
                >
                  {t('clearFilters')}
                </Button>
              )}
              <Dropdown
                trigger={['click']}
                placement="bottomRight"
                menu={{
                  selectedKeys: filters.status ? [filters.status] : [],
                  items: [
                    { key: 'all', label: t('allStatuses'), onClick: () => applyFilters({ ...filters, status: undefined }) },
                    ...Object.keys(statusConfig).map((status) => ({
                      key: status,
                      label: t(statusConfig[status].labelKey),
                      onClick: () => applyFilters({ ...filters, status: status as TransactionStatus }),
                    })),
                  ],
                }}
              >
                <Button size="small">
                  <Space size={8}>
                    <Filter style={{ width: 16, height: 16 }} />
                    {filters.status ? t(statusConfig[filters.status].labelKey) : t('status')}
                  </Space>
                </Button>
              </Dropdown>

              <Dropdown
                trigger={['click']}
                placement="bottomRight"
                menu={{
                  selectedKeys: filters.type ? [filters.type] : [],
                  items: [
                    { key: 'all', label: t('allTypes'), onClick: () => applyFilters({ ...filters, type: undefined }) },
                    ...Object.keys(typeConfig).map((type) => ({
                      key: type,
                      label: t(typeConfig[type].labelKey),
                      onClick: () => applyFilters({ ...filters, type: type as TransactionType }),
                    })),
                  ],
                }}
              >
                <Button size="small">
                  <Space size={8}>
                    <ArrowLeftRight style={{ width: 16, height: 16 }} />
                    {filters.type ? t(typeConfig[filters.type]?.labelKey ?? 'typeTransfer') : t('type')}
                  </Space>
                </Button>
              </Dropdown>
            </Space>
          }
        />

        {/* Stats Cards */}
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12} md={8}>
            <StatCard
              label={t('totalIn')}
              icon={ArrowDownLeft}
              value={isLoading ? <Skeleton.Input active size="small" style={{ height: 28, width: 96 }} /> : formatAmount(totalIn, 'IDR')}
            />
          </Col>
          <Col xs={24} sm={12} md={8}>
            <StatCard
              label={t('totalOut')}
              icon={ArrowUpRight}
              tone="danger"
              value={isLoading ? <Skeleton.Input active size="small" style={{ height: 28, width: 96 }} /> : formatAmount(totalOut, 'IDR')}
            />
          </Col>
          <Col xs={24} sm={12} md={8}>
            <StatCard
              label={t('totalTransactions')}
              icon={ArrowLeftRight}
              value={metrics?.totalTransactions ?? 0}
              foot={`${pendingCount} ${t('statusPending')}`}
            />
          </Col>
        </Row>

        {/* Transactions Table */}
        <Card
          title={<Typography.Text strong style={{ fontSize: 18 }}>{t('transactionList')}</Typography.Text>}
          extra={<Tag variant="filled" className="font-mono">{t('pageNumber', { page: page + 1 })}</Tag>}
        >
          <Row justify="space-between" align="middle" gutter={[12, 12]} style={{ marginBottom: 16 }}>
            <Col>
              <Segmented
                options={[
                  { label: t('filterAll'), value: 'all' },
                  { label: t('filterIn'), value: 'in' },
                  { label: t('filterOut'), value: 'out' },
                ]}
                value={direction}
                onChange={(value) =>
                  withViewTransition(() =>
                    flushSync(() => setDirection(value as 'all' | 'in' | 'out')),
                  )
                }
              />
            </Col>
            <Col>
              <Input
                allowClear
                prefix={<Search style={{ width: 16, height: 16 }} aria-hidden="true" />}
                placeholder={t('searchPlaceholder')}
                aria-label={t('searchPlaceholder')}
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                style={{ maxWidth: 280 }}
              />
            </Col>
          </Row>
          {isLoading ? (
            <Space orientation="vertical" size={16} style={{ width: '100%' }}>
              {[1, 2, 3, 4, 5].map((i) => (
                <Skeleton.Input key={i} active style={{ height: 64, width: '100%' }} />
              ))}
            </Space>
          ) : (
            <>
              <div className="hidden md:block" style={{ viewTransitionName: 'transactions-list' }}>
                <Table<Transaction>
                  columns={columns}
                  dataSource={visibleTransactions}
                  rowKey="id"
                  rowClassName={() => 'payu-participant-row'}
                  pagination={false}
                  loading={isLoading}
                  locale={{ emptyText: <Typography.Text type="secondary">{t('emptyTable')}</Typography.Text> }}
                />
              </div>

              {/* Mobile Layout */}
              <div className="md:hidden">
                <Space orientation="vertical" size={16} style={{ width: '100%' }}>
                  {visibleTransactions.map((transaction: Transaction) => {
                    const status = statusConfig[transaction.status];
                    const type = typeConfig[transaction.type] || typeConfig.INTERNAL_TRANSFER;
                    const StatusIcon = status.icon;
                    const TypeIcon = type.icon;

                    return (
                      <div key={transaction.id} style={{ borderBottom: "1px solid var(--ant-color-border-secondary)", paddingBottom: 16 }}>
                        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
                          <Row justify="space-between" align="middle">
                            <Space size={12}>
                              <div style={{
                                width: 40,
                                height: 40,
                                borderRadius: 12,
                                display: 'flex',
                                alignItems: 'center',
                                justifyContent: 'center',
                                border: '1px solid',
                                ...(isCreditType(transaction.type)
                                  ? { backgroundColor: token.colorPrimaryBg, borderColor: token.colorPrimaryBorder }
                                  : { backgroundColor: token.colorFillTertiary, borderColor: token.colorBorderSecondary }
                                )
                              }}>
                                <TypeIcon style={{
                                  width: 20, height: 20,
                                  color: isCreditType(transaction.type) ? token.colorPrimaryText : token.colorTextDescription
                                }} />
                              </div>
                              <div>
                                <Typography.Text strong>{t(type.labelKey)}</Typography.Text>
                                <div>
                                  <Typography.Text type="secondary" className="text-xs">{formatDate(transaction.createdAt)}</Typography.Text>
                                </div>
                              </div>
                            </Space>
                            <Tag variant="filled" color={status.color} className="font-semibold text-xs">
                              <StatusIcon style={{ width: 12, height: 12, marginRight: 4 }} />
                              {t(status.labelKey)}
                            </Tag>
                          </Row>
                          <Divider style={{ margin: 0 }} />
                          <Row justify="space-between" align="middle">
                            <Typography.Text type="secondary" ellipsis={{ tooltip: transaction.description }} style={{ maxWidth: 150 }}>
                              {transaction.description}
                            </Typography.Text>
                            <Typography.Text strong className="tabular-nums" type={isCreditType(transaction.type) ? undefined : 'secondary'}>
                              {isCreditType(transaction.type) ? '+' : '-'}{formatAmount(transaction.amount, transaction.currency)}
                            </Typography.Text>
                          </Row>
                          <Divider style={{ margin: 0 }} />
                          <Space size={8} style={{ width: '100%' }}>
                            <Button
                              type="text"
                              size="small"
                              icon={<Eye style={{ width: 16, height: 16 }} aria-hidden="true" />}
                              onClick={() => openDetail(transaction)}
                              style={{ flex: 1 }}
                            >
                              {t('details')}
                            </Button>
                            {canCancel(transaction.status) && (
                              <Button
                                type="text"
                                danger
                                size="small"
                                icon={<X style={{ width: 16, height: 16 }} aria-hidden="true" />}
                                onClick={() => handleCancelClick(transaction)}
                                style={{ flex: 1 }}
                              >
                                {t('cancelTransaction')}
                              </Button>
                            )}
                          </Space>
                        </Space>
                      </div>
                    );
                  })}
                </Space>
              </div>

              {visibleTransactions.length === 0 ? (
                <div style={{ textAlign: 'center', padding: '32px 0' }}>
                  <div style={{
                    width: 64,
                    height: 64,
                    backgroundColor: token.colorFillTertiary,
                    borderRadius: '50%',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    margin: '0 auto 16px'
                  }}>
                    <AlertCircle style={{ width: 32, height: 32, color: token.colorTextTertiary }} />
                  </div>
                  <Typography.Title level={3} style={{ margin: 0 }}>{t('emptyTitle')}</Typography.Title>
                  <Typography.Text type="secondary">
                    {t('emptyDescription')}
                  </Typography.Text>
                </div>
              ) : null}

              {/* Pagination */}
              {transactions && transactions.length > 0 && (
                <>
                  <Divider style={{ margin: '24px 0' }} />
                  <Row justify="space-between" align="middle">
                    <Button
                      size="small"
                      onClick={() => changePage(Math.max(0, page - 1))}
                      disabled={page === 0}
                    >
                      {t('previousPage')}
                    </Button>
                    <Typography.Text type="secondary">
                      {t('transactionCount', { count: visibleTransactions.length })} · {t('pageNumber', { page: page + 1 })}
                    </Typography.Text>
                    <Button
                      size="small"
                      onClick={() => changePage(page + 1)}
                      disabled={!transactions || transactions.length < 20}
                    >
                      {t('nextPage')}
                    </Button>
                  </Row>
                </>
              )}
            </>
          )}
        </Card>
      </Space>

      {/* Cancel Confirmation Dialog */}
      <Modal open={isCancelDialogOpen} onCancel={closeCancelDialog} footer={null} centered width={512} title={<Typography.Title level={4} style={{ marginBottom: 4 }}><Space size={8}><AlertCircle style={{ width: 20, height: 20, color: token.colorError }} />{t('cancelTransactionTitle')}</Space></Typography.Title>}>
        <Space orientation="vertical" size={16} style={{ width: '100%' }}>
          <Typography.Text type="secondary">
            {t('cancelConfirm')}
          </Typography.Text>
          {selectedTransaction && (
            <Card size="small">
              <Space orientation="vertical" size={8} style={{ width: '100%' }}>
                <Row justify="space-between">
                  <Typography.Text type="secondary">{t('reference')}</Typography.Text>
                  <Typography.Text className="font-mono">{selectedTransaction.referenceNumber}</Typography.Text>
                </Row>
                <Row justify="space-between">
                  <Typography.Text type="secondary">{t('description')}</Typography.Text>
                  <Typography.Text ellipsis={{ tooltip: selectedTransaction.description }} style={{ maxWidth: 150 }}>{selectedTransaction.description}</Typography.Text>
                </Row>
                <Row justify="space-between">
                  <Typography.Text type="secondary">{t('amount')}</Typography.Text>
                  <Typography.Text strong style={{ fontVariantNumeric: "tabular-nums" }}>
                    {formatAmount(selectedTransaction.amount, selectedTransaction.currency)}
                  </Typography.Text>
                </Row>
              </Space>
            </Card>
          )}
          <Row justify="end" gutter={8}>
            <Col>
              <Button onClick={closeCancelDialog}>
                {t('cancel')}
              </Button>
            </Col>
            <Col>
              <Button
                danger
                type="primary"
                onClick={handleConfirmCancel}
                disabled={cancelTransaction.isPending}
              >
                {cancelTransaction.isPending ? t('cancelling') : t('yesCancel')}
              </Button>
            </Col>
          </Row>
        </Space>
      </Modal>

      {/* Transaction Detail Dialog */}
      <Modal
        open={detailTransaction !== null}
        onCancel={closeDetail}
        footer={null}
        centered
        width={512}
        title={
          <Typography.Title level={4} style={{ marginBottom: 4 }}>
            {t('details')}
          </Typography.Title>
        }
      >
        {detailTransaction && (
          <Space orientation="vertical" size={16} style={{ width: '100%' }}>
            <Card size="small">
              <Space orientation="vertical" size={12} style={{ width: '100%' }}>
                <Row justify="space-between" align="middle">
                  <Typography.Text type="secondary">{t('reference')}</Typography.Text>
                  <Space size={4}>
                    <Typography.Text className="font-mono">{detailTransaction.referenceNumber}</Typography.Text>
                    <Button
                      type="text"
                      size="small"
                      onClick={() => copyReference(detailTransaction.referenceNumber)}
                      aria-label={
                        copiedReference === detailTransaction.referenceNumber
                          ? t('referenceCopied')
                          : t('copyReference')
                      }
                      icon={
                        copiedReference === detailTransaction.referenceNumber ? (
                          <span className="animate-seal-lock" style={{ display: 'inline-flex' }}>
                            <CheckCircle2 style={{ width: 16, height: 16 }} aria-hidden="true" />
                          </span>
                        ) : (
                          <Copy style={{ width: 16, height: 16 }} aria-hidden="true" />
                        )
                      }
                      style={{ minWidth: 44, minHeight: 44 }}
                    />
                  </Space>
                </Row>
                <Row justify="space-between" align="middle">
                  <Typography.Text type="secondary">{t('description')}</Typography.Text>
                  <Typography.Text style={{ maxWidth: 280, textAlign: 'right' }}>
                    {detailTransaction.description}
                  </Typography.Text>
                </Row>
                <Row justify="space-between" align="middle">
                  <Typography.Text type="secondary">{t('type')}</Typography.Text>
                  <Tag>{t((typeConfig[detailTransaction.type] ?? typeConfig.INTERNAL_TRANSFER).labelKey)}</Tag>
                </Row>
                <Row justify="space-between" align="middle">
                  <Typography.Text type="secondary">{t('status')}</Typography.Text>
                  <Tag variant="filled" color={statusConfig[detailTransaction.status]?.color}>
                    {statusConfig[detailTransaction.status] ? t(statusConfig[detailTransaction.status].labelKey) : detailTransaction.status}
                  </Tag>
                </Row>
                <Row justify="space-between" align="middle">
                  <Typography.Text type="secondary">{t('amount')}</Typography.Text>
                  <Typography.Text strong style={{ fontVariantNumeric: 'tabular-nums' }}>
                    {formatAmount(detailTransaction.amount, detailTransaction.currency)}
                  </Typography.Text>
                </Row>
                <Row justify="space-between" align="middle">
                  <Typography.Text type="secondary">{t('date')}</Typography.Text>
                  <Typography.Text type="secondary">{formatDate(detailTransaction.createdAt)}</Typography.Text>
                </Row>
                {detailTransaction.failureReason && (
                  <Row justify="space-between" align="middle">
                    <Typography.Text type="secondary">{t('failureReason')}</Typography.Text>
                    <Typography.Text type="danger" style={{ maxWidth: 280, textAlign: 'right' }}>
                      {detailTransaction.failureReason}
                    </Typography.Text>
                  </Row>
                )}
              </Space>
            </Card>
            {canCancel(detailTransaction.status) && (
              <Button danger block onClick={() => cancelFromDetail(detailTransaction)}>
                {t('cancelTransaction')}
              </Button>
            )}
            <Button type="primary" block onClick={closeDetail}>
              {t('close')}
            </Button>
          </Space>
        )}
      </Modal>
    </DashboardLayout>
  );
}
