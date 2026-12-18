'use client';


import React, { useState, useEffect } from 'react';
import { flushSync } from "react-dom";
import { createLocaleHref } from "@/lib/navigation";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import {
  Calendar,
  Clock,
  Trash2,
  Edit3,
  Plus,
  Loader2,
  AlertCircle,
  CheckCircle2,
} from '@/components/icons';
import { useTranslations } from 'next-intl';
import { Alert, Button, Card, Col, Empty, Input, Modal, Row, Select, Space, Switch, Tag, Typography, theme } from 'antd';
import {
  useScheduledTransfers,
  useUpdateScheduledTransfer,
  useCancelScheduledTransfer,
  usePauseScheduledTransfer,
  useResumeScheduledTransfer,
} from '@/hooks';
import { useAuthStore } from '@/stores/authStore';
import { useUIStore } from '@/stores';
import type { ScheduledTransfer } from '@/services/TransactionService';
import { addCurrency, asMoney, compareCurrency, formatCurrency, parseCurrencyExact } from '@/lib/currency';
import { ON_BRAND, ON_LIME } from '@/theme/tokens';
import { useAnimatedMoney, withViewTransition } from '@/lib/motion';
import { notify as toast } from '@/lib/notify';

const { Title, Text } = Typography;

interface ScheduledStatProps {
  label: string;
  value: React.ReactNode;
  icon: React.ComponentType<{ style?: React.CSSProperties }>;
  tone?: 'default' | 'warning' | 'muted';
  foot?: React.ReactNode;
}

function ScheduledStat({ label, value, icon: Icon, tone = 'default', foot }: ScheduledStatProps) {
  const { token } = theme.useToken();
  const toneStyle = {
    default: {
      backgroundColor: token.colorPrimaryBg,
      borderColor: token.colorPrimaryBorder,
      color: token.colorPrimaryText,
    },
    warning: {
      backgroundColor: token.colorWarningBg,
      borderColor: token.colorWarningBorder,
      color: token.colorWarningText,
    },
    muted: {
      backgroundColor: token.colorFillTertiary,
      borderColor: token.colorBorderSecondary,
      color: token.colorTextTertiary,
    },
  }[tone];

  return (
    <Card styles={{ body: { padding: 20, height: '100%' } }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
        <Text type="secondary" style={{ fontSize: 13, fontWeight: 500 }}>{label}</Text>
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
      <Title level={2} style={{ margin: '12px 0 0', fontVariantNumeric: 'tabular-nums', letterSpacing: '-0.02em' }}>
        {value}
      </Title>
      {foot ? <Text type="secondary" style={{ fontSize: 12 }}>{foot}</Text> : null}
    </Card>
  );
}

export default function ScheduledTransfersPage() {
  const t = useTranslations("scheduledTransfers");
  const { token } = theme.useToken();
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const { accountId: storeAccountId } = useAuthStore();
  const accountId = storeAccountId ?? '';
  const bcp47Locale = 'id-ID'; // Single-locale app (Indonesian only)

  const { data: rawTransfers, isLoading } = useScheduledTransfers(accountId);
  const transfers = Array.isArray(rawTransfers) ? rawTransfers : [];
  const updateTransfer = useUpdateScheduledTransfer();
  const cancelTransfer = useCancelScheduledTransfer();
  const pauseTransfer = usePauseScheduledTransfer();
  const resumeTransfer = useResumeScheduledTransfer();

  const [selectedTransfer, setSelectedTransfer] = useState<ScheduledTransfer | null>(null);
  const [isEditModalOpen, setIsEditModalOpen] = useState(false);
  const [isCancelModalOpen, setIsCancelModalOpen] = useState(false);
  const [nowMs, setNowMs] = useState(0);
  useEffect(() => {
    const frame = requestAnimationFrame(() => setNowMs(Date.now()));
    const timer = window.setInterval(() => setNowMs(Date.now()), 30000);
    return () => {
      cancelAnimationFrame(frame);
      window.clearInterval(timer);
    };
  }, []);

  const [editForm, setEditForm] = useState<{
    amount: string;
    description: string;
    scheduleType: 'ONE_TIME' | 'RECURRING_DAILY' | 'RECURRING_WEEKLY' | 'RECURRING_MONTHLY' | 'RECURRING_CUSTOM';
  }>({
    amount: '0.0000',
    description: '',
    scheduleType: 'ONE_TIME',
  });

  const handleOpenEditModal = (transfer: ScheduledTransfer) => {
    if (updateTransfer.isError) updateTransfer.reset();
    withViewTransition(() =>
      flushSync(() => {
        setSelectedTransfer(transfer);
        setEditForm({
          amount: transfer.amount,
          description: transfer.description || '',
          scheduleType: transfer.scheduleType,
        });
        setIsEditModalOpen(true);
      }),
    );
  };

  const handleOpenCancelModal = (transfer: ScheduledTransfer) => {
    if (cancelTransfer.isError) cancelTransfer.reset();
    withViewTransition(() =>
      flushSync(() => {
        setSelectedTransfer(transfer);
        setIsCancelModalOpen(true);
      }),
    );
  };

  const handleUpdate = async () => {
    if (!selectedTransfer) return;
    if (!editForm.amount.trim() || compareCurrency(editForm.amount, '0') <= 0) {
      toast.warning(t('amountError'));
      return;
    }

    try {
      await updateTransfer.mutateAsync({
        id: selectedTransfer.id,
        data: {
          amount: parseCurrencyExact(editForm.amount),
          description: editForm.description,
          scheduleType: editForm.scheduleType,
        },
      });
      withViewTransition(() =>
        flushSync(() => {
          setIsEditModalOpen(false);
          setSelectedTransfer(null);
        }),
      );
    } catch {
      // Inline alert shows the failure; keep the modal open for retry.
    }
  };

  const handleCancel = async () => {
    if (!selectedTransfer) return;

    try {
      await cancelTransfer.mutateAsync(selectedTransfer.id);
      withViewTransition(() =>
        flushSync(() => {
          setIsCancelModalOpen(false);
          setSelectedTransfer(null);
        }),
      );
    } catch {
      // Inline alert shows the failure; keep the modal open for retry.
    }
  };

  const handlePause = async (transfer: ScheduledTransfer) => {
    try {
      await pauseTransfer.mutateAsync(transfer.id);
    } catch {
      toast.error(t('pauseError'));
    }
  };

  const handleResume = async (transfer: ScheduledTransfer) => {
    try {
      await resumeTransfer.mutateAsync(transfer.id);
    } catch {
      toast.error(t('resumeError'));
    }
  };

  const STATUS_TAG: Record<string, { color: 'green' | 'orange' | 'red' | 'default' }> = {
    ACTIVE: { color: 'green' },
    PAUSED: { color: 'orange' },
    CANCELLED: { color: 'red' },
    COMPLETED: { color: 'default' },
  };

  const STATUS_LABEL: Record<string, string> = {
    ACTIVE: t('statusActive'),
    PAUSED: t('statusPaused'),
    CANCELLED: t('statusCancelled'),
    COMPLETED: t('statusCompleted'),
    FAILED: t('statusFailed'),
  };

  const getStatusBadge = (status: string) => {
    const config = STATUS_TAG[status] || STATUS_TAG.ACTIVE;
    return (
      <Tag variant="filled" color={config.color}>
        {STATUS_LABEL[status] ?? status}
      </Tag>
    );
  };

  const getScheduleTypeLabel = (type: string) => {
    const labels: Record<string, string> = {
      ONE_TIME: t('scheduleTypeOneTime'),
      RECURRING_DAILY: t('scheduleTypeDaily'),
      RECURRING_WEEKLY: t('scheduleTypeWeekly'),
      RECURRING_MONTHLY: t('scheduleTypeMonthly'),
      RECURRING_CUSTOM: t('scheduleTypeCustom'),
    };
    return labels[type] || type;
  };

  const upcomingTransfers = transfers
    .filter((tr) => tr.status === 'ACTIVE')
    .sort(
      (a, b) =>
        new Date(a.nextExecutionDate).getTime() -
        new Date(b.nextExecutionDate).getTime(),
    )
    .slice(0, 4);

  const now = new Date();
  const activeTransfers = transfers.filter((tr) => tr.status === 'ACTIVE');
  const scheduledThisMonth = activeTransfers.filter((tr) => {
    const next = new Date(tr.nextExecutionDate);
    return (
      next.getMonth() === now.getMonth() &&
      next.getFullYear() === now.getFullYear()
    );
  });
  const scheduledThisMonthTotal = scheduledThisMonth.reduce(
    (sum, tr) => addCurrency(sum, tr.amount),
    asMoney('0'),
  );
  const completedCount = transfers.filter(
    (tr) => tr.status === 'COMPLETED',
  ).length;
  const inSevenDays = new Date(now.getTime() + 7 * 24 * 60 * 60 * 1000);
  const waitingCount = activeTransfers.filter((tr) => {
    const next = new Date(tr.nextExecutionDate);
    return next >= now && next <= inSevenDays;
  }).length;

  const initialsOf = (name: string) =>
    name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((word) => word[0])
      .join('')
      .toUpperCase();

  const formatCountdown = (nextDate: string) => {
    if (!nowMs) return '';
    const diff = new Date(nextDate).getTime() - nowMs;
    const abs = Math.abs(diff);
    const formatter = new Intl.RelativeTimeFormat(bcp47Locale, {
      numeric: 'auto',
    });
    if (abs < 60_000) return formatter.format(Math.round(diff / 1000), 'second');
    if (abs < 3_600_000) return formatter.format(Math.round(diff / 60_000), 'minute');
    if (abs < 86_400_000) return formatter.format(Math.round(diff / 3_600_000), 'hour');
    return formatter.format(Math.round(diff / 86_400_000), 'day');
  };

  const animatedMonthlyTotal = useAnimatedMoney(
    String(scheduledThisMonthTotal),
    { fromZero: true },
  );

  const scheduleLine = (transfer: ScheduledTransfer) => {
    const next = new Date(transfer.nextExecutionDate).toLocaleDateString(
      bcp47Locale,
      { day: 'numeric', month: 'short' },
    );
    const every = transfer.dayOfMonth
      ? t('everyDate', { day: transfer.dayOfMonth })
      : getScheduleTypeLabel(transfer.scheduleType);
    return `${every} · ${t('nextAt', { date: next })}`;
  };

  return (
    <DashboardLayout>
      <Space orientation="vertical" size={24} style={{ width: '100%' }}>
        <PageHeader
          title={t("title")}
          subtitle={t("subtitle")}
          actions={
            <Button href={createLocaleHref("/transfer")} type="primary" size="small">
              <Plus style={{ marginRight: 8 }} /> {t('newSchedule')}
            </Button>
          }
        />
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12} lg={8}>
            <ScheduledStat
              label={t('statScheduledThisMonth')}
              icon={Calendar}
              value={
                <>
                  <span aria-hidden="true">
                    {formatCurrency(animatedMonthlyTotal, { locale: bcp47Locale })}
                  </span>
                  <span className="sr-only">
                    {formatCurrency(scheduledThisMonthTotal, { locale: bcp47Locale })}
                  </span>
                </>
              }
              foot={t('statActiveFoot', { count: activeTransfers.length })}
            />
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <ScheduledStat
              label={t('statSucceeded')}
              icon={CheckCircle2}
              value={completedCount}
            />
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <ScheduledStat
              label={t('statWaiting')}
              icon={Clock}
              tone="warning"
              value={waitingCount}
              foot={t('statWaitingFoot')}
            />
          </Col>
        </Row>
        <Row gutter={[16, 16]} align="stretch">
          <Col xs={24} lg={16}>
            <Card
              style={{ height: '100%' }}
              title={
                <div>
                  <Title level={2} style={{ margin: 0, fontSize: 18 }}>
                    {t('activeScheduleTitle')}
                  </Title>
                  <Text type="secondary" style={{ fontSize: 13 }}>
                    {t('activeScheduleSubtitle')}
                  </Text>
                </div>
              }
              extra={<Tag color="success" style={{ marginInlineEnd: 0 }}>{t('activeBadge')}</Tag>}
            >
              {isLoading ? (
                <div style={{ display: 'flex', justifyContent: 'center', padding: 48 }}>
                  <Loader2 className="animate-spin" style={{ width: 32, height: 32, color: token.colorPrimaryText }} />
                </div>
              ) : transfers.length === 0 ? (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description={
                    <Space orientation="vertical" size={8}>
                      <Text type="secondary">{t('emptyTitle')}</Text>
                      <Button href={createLocaleHref("/transfer")} type="primary" size="small">{t('emptyAction')}</Button>
                    </Space>
                  }
                />
              ) : (
                <div>
                  {transfers.map((transfer) => {
                    const name = transfer.description || t('defaultDescription');
                    const canToggle =
                      transfer.status === 'ACTIVE' || transfer.status === 'PAUSED';
                    return (
                      <div
                        key={transfer.id}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          gap: 12,
                          padding: '14px 0',
                          borderBottom: `1px solid ${token.colorBorderSecondary}`,
                          viewTransitionName:
                            selectedTransfer?.id === transfer.id &&
                            (isEditModalOpen || isCancelModalOpen)
                              ? 'schedule-focus'
                              : undefined,
                        }}
                      >
                        <span
                          aria-hidden="true"
                          style={{
                            width: 40,
                            height: 40,
                            flex: 'none',
                            borderRadius: 9999,
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            fontWeight: 600,
                            fontSize: 12,
                            backgroundColor: token.colorPrimaryBg,
                            color: token.colorPrimaryText,
                          }}
                        >
                          {initialsOf(name)}
                        </span>
                        <div style={{ flex: 1, minWidth: 0 }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                            <Text strong style={{ fontSize: 14 }}>{name}</Text>
                            {transfer.status !== 'ACTIVE' && getStatusBadge(transfer.status)}
                          </div>
                          <Text type="secondary" style={{ fontSize: 12 }}>
                            {scheduleLine(transfer)}
                            {transfer.status === 'ACTIVE' && nowMs > 0
                              ? ` · ${formatCountdown(transfer.nextExecutionDate)}`
                              : ''}
                          </Text>
                        </div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                          <Text strong style={{ fontSize: 13, whiteSpace: 'nowrap', fontVariantNumeric: 'tabular-nums' }}>
                            {formatCurrency(transfer.amount, { locale: bcp47Locale })}
                          </Text>
                          {canToggle && (
                            <label
                              style={{
                                display: 'inline-flex',
                                alignItems: 'center',
                                paddingBlock: 11,
                                marginBlock: -11,
                                cursor: 'pointer',
                              }}
                            >
                              <Switch
                                checked={transfer.status === 'ACTIVE'}
                                loading={pauseTransfer.isPending || resumeTransfer.isPending}
                                onChange={(checked) => {
                                  void (checked ? handleResume(transfer) : handlePause(transfer));
                                }}
                                aria-label={t('switchAria', { name })}
                              />
                            </label>
                          )}
                          {transfer.status === 'ACTIVE' && (
                            <Button
                              size="small"
                              onClick={() => handleOpenEditModal(transfer)}
                              disabled={updateTransfer.isPending}
                              aria-label={t('ariaEdit')}
                            >
                              <Edit3 style={{ width: 16, height: 16 }} />
                            </Button>
                          )}
                          {canToggle && (
                            <Button
                              danger
                              size="small"
                              onClick={() => handleOpenCancelModal(transfer)}
                              disabled={cancelTransfer.isPending}
                              aria-label={t('ariaDelete')}
                            >
                              <Trash2 style={{ width: 16, height: 16 }} />
                            </Button>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </Card>
          </Col>
          <Col xs={24} lg={8}>
            <Card
              style={{ height: '100%' }}
              title={
                <Title level={2} style={{ margin: 0, fontSize: 18 }}>
                  {t('weekTitle')}
                </Title>
              }
            >
              {upcomingTransfers.length === 0 ? (
                <Text type="secondary">{t('weekEmpty')}</Text>
              ) : (
                <div style={{ position: 'relative' }}>
                  {upcomingTransfers.length > 1 && (
                    <span
                      aria-hidden="true"
                      style={{
                        position: 'absolute',
                        left: 17,
                        top: 18,
                        bottom: 18,
                        width: 2,
                        borderRadius: 9999,
                        background: token.colorBorderSecondary,
                      }}
                    />
                  )}
                  <Space orientation="vertical" size={16} style={{ width: '100%' }}>
                    {upcomingTransfers.map((transfer, index) => (
                      <div
                        key={transfer.id}
                        className="payu-timeline-item"
                        style={{ display: 'flex', alignItems: 'center', gap: 12, position: 'relative' }}
                      >
                        <div
                          style={{
                            width: 36,
                            height: 36,
                            flex: 'none',
                            borderRadius: 9999,
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            fontWeight: 600,
                            fontSize: 12,
                            zIndex: 1,
                            ...(index === 0
                              ? { backgroundColor: token.colorPrimary, color: onPrimary }
                              : {
                                  backgroundColor: token.colorPrimaryBg,
                                  border: `1px solid ${token.colorPrimaryBorder}`,
                                  color: token.colorPrimaryText,
                                }),
                          }}
                        >
                          {new Date(transfer.nextExecutionDate).getDate()}
                        </div>
                        <div style={{ flex: 1, minWidth: 0 }}>
                          <Text
                            strong
                            style={{
                              display: 'block',
                              fontSize: 13,
                              overflow: 'hidden',
                              textOverflow: 'ellipsis',
                              whiteSpace: 'nowrap',
                            }}
                          >
                            {transfer.description || t('defaultDescription')}
                          </Text>
                          <Text type="secondary" style={{ fontSize: 12 }}>
                            {formatCurrency(transfer.amount, { locale: bcp47Locale })}
                            {nowMs > 0
                              ? ` · ${formatCountdown(transfer.nextExecutionDate)}`
                              : ''}
                          </Text>
                        </div>
                      </div>
                    ))}
                  </Space>
                </div>
              )}
            </Card>
          </Col>
        </Row>
      </Space>

      {/* Edit Modal */}
      <Modal open={isEditModalOpen} onCancel={() => withViewTransition(() => flushSync(() => { setIsEditModalOpen(false); setSelectedTransfer(null); }))} footer={null} centered width={512} title={<Title level={2} style={{ marginBottom: 4 }}>{t('editModalTitle')}</Title>}>
        <Space orientation="vertical" size={16} style={{ width: '100%' }}>
          <Text type="secondary">
            {t('editModalDescription')}
          </Text>

          {updateTransfer.isError && (
            <Alert
              type="error"
              showIcon
              icon={<AlertCircle style={{ width: 16, height: 16, color: 'var(--ant-color-error)' }} />}
              description={<Text type="danger">{t('editError')}</Text>}
            />
          )}

          <Space orientation="vertical" size={16} style={{ width: '100%' }}>
            <Space orientation="vertical" size={8} style={{ width: '100%' }}>
              <label htmlFor="scheduled-amount" style={{ fontSize: 14, fontWeight: 500 }}>{t('amountLabel')}</label>
              <Input id="scheduled-amount"
                type="text"
                inputMode="decimal"
                value={editForm.amount}
                onChange={(e) => setEditForm((prev) => ({ ...prev, amount: e.target.value }))}
                placeholder="100000"
              />
            </Space>

            <Space orientation="vertical" size={8} style={{ width: '100%' }}>
              <label htmlFor="scheduled-description" style={{ fontSize: 14, fontWeight: 500 }}>{t('descriptionLabel')}</label>
              <Input id="scheduled-description"
                type="text"
                value={editForm.description}
                onChange={(e) => setEditForm((prev) => ({ ...prev, description: e.target.value }))}
                placeholder={t('descriptionPlaceholder')}
              />
            </Space>

            <Space orientation="vertical" size={8} style={{ width: '100%' }}>
              <label htmlFor="scheduled-type" style={{ fontSize: 14, fontWeight: 500 }}>{t('scheduleTypeLabel')}</label>
              <Select id="scheduled-type"
                style={{ width: '100%' }}
                value={editForm.scheduleType}
                onChange={(value: string) => setEditForm((prev) => ({ ...prev, scheduleType: value as typeof prev.scheduleType }))}
                options={[
                  { value: 'ONE_TIME', label: t('scheduleTypeOneTime') },
                  { value: 'RECURRING_DAILY', label: t('scheduleTypeDaily') },
                  { value: 'RECURRING_WEEKLY', label: t('scheduleTypeWeekly') },
                  { value: 'RECURRING_MONTHLY', label: t('scheduleTypeMonthly') },
                ]}
              />
            </Space>
          </Space>

          <Row justify="end" gutter={8}>
            <Col>
              <Button onClick={() => withViewTransition(() => flushSync(() => { setIsEditModalOpen(false); setSelectedTransfer(null); }))}>
                {t('cancelButton')}
              </Button>
            </Col>
            <Col>
              <Button type="primary" onClick={handleUpdate} disabled={updateTransfer.isPending}>
                {updateTransfer.isPending ? (
                  <Loader2 className="animate-spin" style={{ width: 16, height: 16, marginRight: 8 }} />
                ) : null}
                {t('saveChanges')}
              </Button>
            </Col>
          </Row>
        </Space>
      </Modal>

      {/* Cancel Confirmation Modal */}
      <Modal open={isCancelModalOpen} onCancel={() => withViewTransition(() => flushSync(() => { setIsCancelModalOpen(false); setSelectedTransfer(null); }))} footer={null} centered width={512} title={<Title level={2} style={{ marginBottom: 4, color: 'var(--ant-color-error)' }}>{t('cancelModalTitle')}</Title>}>
        <Space orientation="vertical" size={16} style={{ width: '100%' }}>
          <Text type="secondary">
            {t('cancelModalDescription')}
          </Text>

          {cancelTransfer.isError && (
            <Alert
              type="error"
              showIcon
              icon={<AlertCircle style={{ width: 16, height: 16, color: 'var(--ant-color-error)' }} />}
              description={<Text type="danger">{t('cancelError')}</Text>}
            />
          )}

          <Row justify="end" gutter={8}>
            <Col>
              <Button onClick={() => withViewTransition(() => flushSync(() => { setIsCancelModalOpen(false); setSelectedTransfer(null); }))}>
                {t('cancelButton')}
              </Button>
            </Col>
            <Col>
              <Button
                danger
                type="primary"
                onClick={handleCancel}
                disabled={cancelTransfer.isPending}
              >
                {cancelTransfer.isPending ? (
                  <Loader2 className="animate-spin" style={{ width: 16, height: 16, marginRight: 8 }} />
                ) : (
                  <Trash2 style={{ width: 16, height: 16, marginRight: 8 }} />
                )}
                {t('cancelConfirm')}
              </Button>
            </Col>
          </Row>
        </Space>
      </Modal>
    </DashboardLayout>
  );
}
