'use client';

import DashboardLayout from '@/components/DashboardLayout';
import { Alert, Button, Space, Row, Col, Card, Typography } from 'antd';
import { useInvestmentAccount, useBuyDeposit, useSellInvestment, useCreateInvestmentAccount } from '@/hooks';
import { useTranslations } from 'next-intl';
import { asMoney, formatCurrency } from '@/lib/currency';
import { BRAND_PANEL_BG, BRAND_PANEL_FG, BRAND_PANEL_MUTED } from '@/theme/tokens';
import { notify as toast } from '@/lib/notify';
import { SkipLink } from "@/lib/a11y";

export default function InvestmentsPage() {
  const t = useTranslations('investments');
  const bcp47Locale = 'id-ID'; // Single-locale app (Indonesian only)
  const {
    data: account,
    isLoading: loadingAccount,
    isError: accountError,
    refetch: refetchAccount,
  } = useInvestmentAccount();
  const buyDeposit = useBuyDeposit();
  const sellInvestment = useSellInvestment();
  const createAccount = useCreateInvestmentAccount();

  const hasAccount = Boolean(account) && !accountError;

  // ponytail: minimal wiring for I1-I5 — buy/sell via real mutations, no extra modal abstraction
  const handleBuy = async () => {
    try {
      let acc = account;
      if (!acc) {
        acc = await createAccount.mutateAsync();
      }
      await buyDeposit.mutateAsync({ accountId: acc.id, amount: asMoney('1000000'), tenure: 12 });
      toast.success(t('buySuccess'));
    } catch (e: unknown) {
      toast.error(e instanceof Error ? e.message : t('buyFailed'));
    }
  };

  const handleSell = async () => {
    try {
      if (!account) {
        toast.error(t('noInvestmentAccount'));
        return;
      }
      await sellInvestment.mutateAsync({ accountId: account.id, transactionId: account.id, amount: asMoney('500000') });
      toast.success(t('sellSuccess'));
    } catch (e: unknown) {
      toast.error(e instanceof Error ? e.message : t('sellFailed'));
    }
  };

  return (
    <DashboardLayout>
      <SkipLink />
      <Space orientation="vertical" size={24} style={{ width: '100%' }}>
        <div>
          <Typography.Title level={1} style={{ marginBottom: 4 }}>{t('title')}</Typography.Title>
          <Typography.Text type="secondary">{t('subtitle')}</Typography.Text>
        </div>

        <Row gutter={[16, 16]}>
          <Col xs={24} lg={16}>
            <Card
              data-testid="portfolio-overview-card"
              style={{
                height: '100%',
                border: 'none',
                background: BRAND_PANEL_BG,
              }}
              styles={{ body: { padding: 24 } }}
            >
              <Typography.Text
                strong
                style={{ fontSize: 13, color: BRAND_PANEL_MUTED }}
              >
                {t('accountBalance')}
              </Typography.Text>
              <Typography.Title
                level={2}
                style={{
                  margin: '8px 0 0',
                  color: BRAND_PANEL_FG,
                  fontVariantNumeric: 'tabular-nums',
                }}
              >
                {loadingAccount
                  ? '...'
                  : account && !accountError
                    ? formatCurrency(account.balance, { withDecimals: false })
                    : t('accountUnavailable')}
              </Typography.Title>
              {/* R-06: a failed load gets an error and a retry, not just a dash. */}
              {accountError && !loadingAccount && (
                <Alert
                  type="error"
                  showIcon
                  style={{ marginTop: 12 }}
                  message={t('accountLoadError')}
                  action={
                    <Button size="small" onClick={() => void refetchAccount()}>
                      {t('retry')}
                    </Button>
                  }
                />
              )}
              {hasAccount && (
                <Typography.Text style={{ color: BRAND_PANEL_MUTED, marginTop: 8 }}>
                  {t('accountSource')}
                </Typography.Text>
              )}
              <Space size={16} style={{ marginTop: 24 }} wrap>
                <Button
                  type="primary"
                  onClick={handleBuy}
                  disabled={buyDeposit.isPending || createAccount.isPending}
                  data-testid="invest-buy-button"
                >
                  {buyDeposit.isPending
                    ? t('processing')
                    : t('buyProduct', {
                        // The amount is fixed for now — say so on the button.
                        amount: formatCurrency('1000000', { locale: bcp47Locale }),
                      })}
                </Button>
                <Button
                  onClick={handleSell}
                  disabled={sellInvestment.isPending}
                  data-testid="invest-sell-button"
                  style={{
                    background: 'transparent',
                    color: BRAND_PANEL_FG,
                    borderColor: 'rgba(255,255,255,0.32)',
                  }}
                >
                  {sellInvestment.isPending ? t('processing') : t('sellProduct')}
                </Button>
              </Space>
            </Card>
          </Col>

          <Col xs={24} lg={8}>
            <Card data-testid="investment-performance-empty" style={{ height: '100%' }}>
              <Typography.Title level={3} style={{ marginBottom: 4 }}>
                {t('performance')}
              </Typography.Title>
              <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8 }}>
                {t('performanceSubtitle')}
              </Typography.Text>
              <Typography.Text type="secondary">
                {t('performanceUnavailable')}
              </Typography.Text>
            </Card>
          </Col>

          <Col xs={24} lg={8}>
            <Card data-testid="investment-risk-empty" style={{ height: '100%' }}>
              <Typography.Title level={3} style={{ marginBottom: 4 }}>
                {t('riskLevel')}
              </Typography.Title>
              <Typography.Text type="secondary">
                {t('riskUnavailable')}
              </Typography.Text>
            </Card>
          </Col>

          <Col xs={24} lg={8}>
            <Card data-testid="investment-allocation-empty" style={{ height: '100%' }}>
              <Typography.Title level={3} style={{ marginBottom: 4 }}>
                {t('allocation')}
              </Typography.Title>
              <Typography.Text type="secondary">
                {t('allocationUnavailable')}
              </Typography.Text>
            </Card>
          </Col>

          <Col xs={24} lg={16}>
            <Card data-testid="investment-products-empty" style={{ height: '100%' }}>
              <Typography.Title level={3} style={{ marginBottom: 4 }}>
                {t('portfolio')}
              </Typography.Title>
              <Typography.Text type="secondary">
                {t('productsUnavailable')}
              </Typography.Text>
            </Card>
          </Col>

          <Col xs={24}>
            <Card data-testid="investment-advice-empty">
              <Typography.Title level={3} style={{ marginBottom: 4 }}>
                {t('advice')}
              </Typography.Title>
              <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8 }}>
                {t('productsSubtitle')}
              </Typography.Text>
              <Typography.Text type="secondary">
                {t('adviceUnavailable')}
              </Typography.Text>
            </Card>
          </Col>
        </Row>
      </Space>
    </DashboardLayout>
  );
}
