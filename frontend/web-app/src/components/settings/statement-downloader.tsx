'use client';

/* eslint-disable no-restricted-syntax -- display percentage uses Number for chart width, not Money arithmetic (ADR-0047 display only) */

import React, { useState, useEffect, useCallback } from 'react';
import { flushSync } from 'react-dom';
import { withViewTransition } from '@/lib/motion';
import { Download, FileText, Calendar, RefreshCw } from '@/components/icons';
import { useTranslations } from 'next-intl';
import { Alert, Button, Card, Col, Row, Select, Space, Tag, Typography, theme } from 'antd';
import StatementService, { Statement } from '@/services/StatementService';
import { getA11yProps } from '@/lib/a11y';
import { useAuthStore } from '@/stores/authStore';

const { Title, Text, Paragraph } = Typography;

const sectionTitleStyle: React.CSSProperties = { margin: 0, fontSize: 18 };
const fieldLabelStyle: React.CSSProperties = {
  display: 'block',
  marginBottom: 6,
  fontSize: 12,
  fontWeight: 600,
  textTransform: 'uppercase',
  letterSpacing: '0.08em',
};
function SectionHead({
  icon,
  title,
  subtitle,
}: {
  icon: React.ReactNode;
  title: string;
  subtitle: string;
}) {
  const { token } = theme.useToken();
  return (
    <Row gutter={[16, 12]} align="middle">
      <Col flex="none">
        <div
          aria-hidden="true"
          style={{
            width: 44,
            height: 44,
            borderRadius: token.borderRadiusLG,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            backgroundColor: token.colorPrimaryBg,
            border: `1px solid ${token.colorPrimaryBorder}`,
            color: token.colorPrimaryText,
          }}
        >
          {icon}
        </div>
      </Col>
      <Col flex="auto" style={{ minWidth: 0 }}>
        <Title level={2} style={sectionTitleStyle}>{title}</Title>
        <Text type="secondary">{subtitle}</Text>
      </Col>
    </Row>
  );
}


export default function StatementDownloader() {
  const t = useTranslations('settings.statements');
  const { token } = theme.useToken();
  const accountId = useAuthStore((state) => state.accountId);
  const [statements, setStatements] = useState<Statement[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isDownloading, setIsDownloading] = useState<string | null>(null);
  const [isGenerating, setIsGenerating] = useState(false);
  // A-04/F-08: one shared error string made a generation failure render the
  // "failed to load the list" alert too — the same failure shown (and
  // announced) twice. The scope decides which card owns the message.
  const [error, setError] = useState<{ scope: 'generator' | 'list' | 'download'; message: string } | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  // Decision (monthly-only): the backend generate contract is StatementGenerationRequest
  // {customerId, accountNumber, year, month} -> YearMonth.of(year, month). It has no
  // quarter/year parameter, so quarterly/annual options could only resend the same
  // {year, month} payload. Keep monthly only instead of shipping misleading options.
  const [selectedYear, setSelectedYear] = useState<number>(new Date().getFullYear());
  const [selectedMonth, setSelectedMonth] = useState<number>(new Date().getMonth() + 1);
  const [page, setPage] = useState<number>(0);
  const [hasMore, setHasMore] = useState<boolean>(false);

  const currentYear = new Date().getFullYear();

  const years = Array.from({ length: currentYear - 2019 }, (_, i) => currentYear - i);

  const loadStatements = useCallback(async (pageNum: number = 0) => {
    if (!accountId) {
      setIsLoading(false);
      return;
    }
    try {
      setIsLoading(true);
      setError(null);
      const result = await StatementService.listStatements(pageNum);
      const data = result.content;
      if (pageNum === 0) {
        setStatements(data);
      } else {
        setStatements(prev => [...prev, ...data]);
      }
      setPage(pageNum);
      setHasMore(!result.last && result.totalPages > pageNum + 1);
    } catch (err) {
      console.error('Failed to load statements:', err instanceof Error ? err.message : 'Unknown error');
      setError({ scope: 'list', message: t('history.errorLoad') });
    } finally {
      setIsLoading(false);
    }
  }, [t, accountId]);

  const handleLoadMore = useCallback(() => {
    if (isLoading || !hasMore) return;
    void loadStatements(page + 1);
  }, [isLoading, hasMore, loadStatements, page]);

  // Reload once the session account arrives after mount (store hydrates async).
  useEffect(() => {
    loadStatements(0);
  }, [loadStatements]);

  // BUG-FE-099: Read from store directly inside async handler to avoid stale closure
  const handleGenerateStatement = useCallback(async () => {
    if (isGenerating) return;
    const { user: currentUser, accountId: currentAccountId } = useAuthStore.getState();
    try {
      setIsGenerating(true);
      setError(null);
      setSuccess(null);

      await StatementService.generateAndDownload({
        customerId: currentUser?.id ?? '',
        accountNumber: currentAccountId ?? '',
        year: selectedYear,
        month: selectedMonth
      });
      await loadStatements();
      withViewTransition(() =>
        flushSync(() => setSuccess(t('generator.success'))),
      );
    } catch (err) {
      console.error('Failed to generate statement:', err);
      setError({
        scope: 'generator',
        message: err instanceof Error ? err.message : t('generator.errorGen'),
      });
    } finally {
      setIsGenerating(false);
    }
  }, [selectedYear, selectedMonth, loadStatements, t, isGenerating]);

  const handleDownload = useCallback(async (statement: Statement) => {
    if (statement.status !== 'COMPLETED') {
      setError({ scope: 'download', message: t('history.notReady') });
      return;
    }
    if (isDownloading) return;

    try {
      setIsDownloading(statement.id);
      setError(null);
      setSuccess(null);

      await StatementService.downloadStatementWithFilename(statement.id);
      withViewTransition(() =>
        flushSync(() => setSuccess(t('generator.success'))),
      );
    } catch (err) {
      console.error('Failed to download statement:', err);
      setError({ scope: 'download', message: t('history.errorDownload') });
    } finally {
      setIsDownloading(null);
    }
  }, [t, isDownloading]);

  const statusTagColor = (status: Statement['status']): 'success' | 'processing' | 'error' => {
    switch (status) {
      case 'COMPLETED':
        return 'success';
      case 'GENERATING':
        return 'processing';
      case 'FAILED':
        return 'error';
      default:
        return 'processing';
    }
  };

  const statusLabel = (status: Statement['status']) => {
    switch (status) {
      case 'COMPLETED':
        return t('history.statusCompleted');
      case 'GENERATING':
        return t('history.statusGenerating');
      case 'FAILED':
        return t('history.statusFailed');
      default:
        return status;
    }
  };

  return (
    <Space orientation="vertical" size={16} style={{ width: '100%' }}>
      {/* Statement Generator Section */}
      <Card style={{ viewTransitionName: 'statement-generator' }}>
        <Space orientation="vertical" size={20} style={{ width: '100%' }}>
          <SectionHead
            icon={<FileText style={{ width: 22, height: 22 }} aria-hidden="true" />}
            title={t('generator.title')}
            subtitle={t('generator.subtitle')}
          />

          {/* Success Message */}
          {success && (
            <Alert
              className="animate-receipt-unfold"
              type="success"
              showIcon
              role="status"
              message={t('generator.successLabel')}
              description={success}
            />
          )}

          {/* Error Message — generation only; list/download errors belong to the history card */}
          {error?.scope === 'generator' && (
            <Alert type="error" showIcon message={t('generator.errorLabel')} description={error.message} />
          )}

          {/* Generator Form */}
          <Row gutter={[12, 12]} align="bottom">
            <Col xs={24} sm={10} md={7}>
              <label htmlFor="statement-year" style={fieldLabelStyle}>{t('generator.year')}</label>
              <Select
                id="statement-year"
                value={selectedYear}
                onChange={(value) => setSelectedYear(Number(value))}
                options={years.map((year) => ({ value: year, label: String(year) }))}
                style={{ width: '100%' }}
                {...getA11yProps({ label: t('a11y.selectYear') })}
              />
            </Col>

            {/* Month Selector (backend generate contract is monthly-only: {year, month}) */}
            <Col xs={24} sm={10} md={7}>
              <label htmlFor="statement-month" style={fieldLabelStyle}>{t('generator.month')}</label>
              <Select
                id="statement-month"
                value={selectedMonth}
                onChange={(value) => setSelectedMonth(Number(value))}
                options={Array.from({ length: 12 }, (_, i) => i + 1).map((month) => ({
                  value: month,
                  label: t(`months.${month}`),
                }))}
                style={{ width: '100%' }}
                {...getA11yProps({ label: t('a11y.selectMonth') })}
              />
            </Col>

            <Col xs={24} sm={4} md={10}>
              <Button
                type="primary"
                size="large"
                block
                loading={isGenerating}
                disabled={isGenerating}
                onClick={handleGenerateStatement}
                icon={
                  isGenerating ? (
                    <RefreshCw
                      className="animate-spin"
                      style={{ width: 18, height: 18 }}
                    />
                  ) : (
                    <FileText style={{ width: 18, height: 18 }} />
                  )
                }
                style={{ minHeight: 40, fontWeight: 600, borderRadius: 9999 }}
                {...getA11yProps({ label: t('a11y.generateButton') })}
              >
                {isGenerating ? t('generator.processing') : t('generator.generate')}
              </Button>
            </Col>
          </Row>
        </Space>
      </Card>

      {/* Statement History Section */}
      <Card
        style={{ viewTransitionName: "statement-history" }}
        styles={{ body: { paddingTop: 20 } }}
      >
        <Space orientation="vertical" size={16} style={{ width: '100%' }}>
          <SectionHead
            icon={<Calendar style={{ width: 22, height: 22 }} aria-hidden="true" />}
            title={t('history.title')}
            subtitle={t('history.subtitle')}
          />

          {!isLoading && error?.scope === 'list' && (
            <Alert
              type="error"
              showIcon
              message={t('history.errorLoad')}
              action={<Button size="small" onClick={() => loadStatements(0)}>{t('history.retry')}</Button>}
            />
          )}
          {error?.scope === 'download' && (
            <Alert type="error" showIcon message={error.message} />
          )}

          {isLoading ? (
            <Card loading style={{ width: '100%' }} />
          ) : statements.length === 0 ? (
            <div style={{ textAlign: 'center', padding: '40px 0' }}>
              <FileText aria-hidden="true" style={{ width: 44, height: 44, color: token.colorTextTertiary }} />
              <Paragraph type="secondary" strong style={{ marginTop: 8, marginBottom: 0 }}>{t('history.empty')}</Paragraph>
              <Text type="secondary">{t('history.emptyDesc')}</Text>
            </div>
          ) : (
            <div>
              {statements.map((statement) => (
                <div
                  key={statement.id}
                  className="payu-participant-row"
                  style={{
                    padding: '16px 0',
                    borderBottom: `1px solid ${token.colorBorderSecondary}`,
                  }}
                >
                  <Row gutter={[12, 12]} align="middle" justify="space-between">
                    <Col xs={24} md={10}>
                      <Space size={12} wrap align="center">
                        <Text strong>{statement.periodFormatted}</Text>
                        <Tag color={statusTagColor(statement.status)} style={{ marginInlineEnd: 0 }}>
                          {statusLabel(statement.status)}
                        </Tag>
                        <Text type="secondary" style={{ fontSize: 12 }}>
                          {t('history.transactionCount', { count: statement.transactionCount })}
                        </Text>
                      </Space>
                    </Col>
                    <Col xs={24} md="auto">
                      <Space size={16} align="center" wrap>
                        {statement.status === 'COMPLETED' && (
                          <div style={{ textAlign: 'right' }}>
                            <Text strong>{statement.closingBalanceFormatted}</Text>
                            <br />
                            <Text type="secondary" style={{ fontSize: 12 }}>{t('history.closingBalance')}</Text>
                          </div>
                        )}
                        <Button
                          type="primary"
                          size="middle"
                          onClick={() => handleDownload(statement)}
                          disabled={statement.status !== 'COMPLETED' || isDownloading === statement.id}
                          loading={isDownloading === statement.id}
                          icon={<Download style={{ width: 16, height: 16 }} aria-hidden="true" />}
                          style={{ minHeight: 40, fontWeight: 600, borderRadius: 9999 }}
                          {...getA11yProps({ label: t('a11y.downloadStatement', { period: statement.periodFormatted }) })}
                        >
                          {t('history.download')}
                        </Button>
                      </Space>
                    </Col>
                  </Row>

                  {/* Transaction Summary */}
                  {statement.status === 'COMPLETED' && (
                    <Space size={24} wrap style={{ width: '100%', marginTop: 12 }}>
                      <div>
                        <Text type="secondary" style={{ fontSize: 12, textTransform: 'uppercase' }}>{t('history.openingBalance')}</Text>
                        <br />
                        <Text strong>{statement.openingBalanceFormatted}</Text>
                      </div>
                      <div>
                        <Text type="secondary" style={{ fontSize: 12, textTransform: 'uppercase' }}>{t('history.totalCredits')}</Text>
                        <br />
                        <Text strong style={{ color: token.colorSuccessText }}>+{statement.totalCreditsFormatted}</Text>
                      </div>
                      <div>
                        <Text type="secondary" style={{ fontSize: 12, textTransform: 'uppercase' }}>{t('history.totalDebits')}</Text>
                        <br />
                        <Text strong style={{ color: token.colorErrorText }}>-{statement.totalDebitsFormatted}</Text>
                      </div>
                      <div>
                        <Text type="secondary" style={{ fontSize: 12, textTransform: 'uppercase' }}>{t('history.closingBalance')}</Text>
                        <br />
                        <Text strong>{statement.closingBalanceFormatted}</Text>
                      </div>
                    </Space>
                  )}
                </div>
              ))}
            </div>
          )}

          {/* Load More Button */}
          {!isLoading && statements.length > 0 && hasMore && (
            <Button
              type="link"
              block
              onClick={handleLoadMore}
              loading={isLoading}
              disabled={isLoading || !hasMore}
              style={{ minHeight: 44, fontWeight: 600, fontSize: 16, borderRadius: 24 }}
              {...getA11yProps({ label: t('a11y.loadMore') })}
            >
              {t('history.loadMore')}
            </Button>
          )}
        </Space>
      </Card>
    </Space>
  );
}
