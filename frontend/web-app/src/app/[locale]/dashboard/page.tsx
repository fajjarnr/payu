"use client";
/* eslint-disable no-restricted-syntax -- bar widths are display geometry, not Money arithmetic (ADR-0047) */

import { useTranslations } from "next-intl";
import { useEffect, useState } from "react";
import dynamic from "next/dynamic";
import {
  useLogout,
  useBalance,
  useUserMetrics,
  useSpendingTrends,
  useCashFlow,
} from "@/hooks";
import { useAuthStore, useUIStore } from "@/stores";
import DashboardLayout from "@/components/DashboardLayout";
import BalanceCard from "@/components/dashboard/BalanceCard";
import QuickActions from "@/components/dashboard/QuickActions";
import {
  Card,
  Col,
  Progress,
  Row,
  Skeleton,
  Space,
  Tag,
  Typography,
  theme,
} from "antd";
import { formatCurrency } from "@/lib/currency";
import { ArrowRightLeft, Download } from "@/components/icons";
import { ON_BRAND, ON_LIME } from "@/theme/tokens";
import { Link } from "@/lib/navigation";

// Below-the-fold activity stays lazy; everything else (carousel, health,
// insights, charts, investments, budget, offers, invest CTA, promo popup)
// lives on its own route — home answers "saldo + ada yang aneh?" and
// nothing else.
const TransferActivity = dynamic(
  () => import("@/components/dashboard/TransferActivity"),
  {
    loading: () => (
      <Skeleton
        active
        title={false}
        paragraph={{ rows: 4 }}
        style={{ height: 200 }}
      />
    ),
  },
);

export default function Home() {
  const logout = useLogout();
  const user = useAuthStore((state) => state.user);
  const t = useTranslations();

  const handleLogout = () => {
    logout.mutate();
  };

  const username = user?.fullName || t("common.user");

  return <Dashboard username={username} handleLogout={handleLogout} />;
}

function Dashboard({
  username,
  handleLogout,
}: {
  username: string;
  handleLogout: () => void;
}) {
  const accountId = useAuthStore((state) => state.accountId);
  const t = useTranslations();
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  // FE-AUDIT-006: analytics events are keyed by account_id (backend BUG-AUTH-013),
  // so queries must use accountId — Keycloak sub returns zero rows.
  const { data: balance, isLoading: balanceLoading } = useBalance(
    accountId || undefined,
  );
  // Mounted, not rendered: FE-AUDIT-006 pins these queries to accountId;
  // dropping them would silently regress the event key.
  useUserMetrics(accountId || undefined);
  const { data: cashFlow } = useCashFlow(accountId || undefined);
  const { data: spendingTrends } = useSpendingTrends(accountId || undefined);
  const { token } = theme.useToken();
  const [barsIn, setBarsIn] = useState(false);
  useEffect(() => {
    const frame = requestAnimationFrame(() => setBarsIn(true));
    return () => cancelAnimationFrame(frame);
  }, []);
  const incomeValue = Number(cashFlow?.income ?? 0);
  const expenseValue = Number(cashFlow?.expenses ?? 0);
  const maxFlow = Math.max(incomeValue, expenseValue, 1);
  const monthLabel = new Date().toLocaleDateString("id-ID", { month: "short" });

  return (
    <DashboardLayout username={username} onLogout={handleLogout}>

      <div className="overflow-x-hidden">
        <Space orientation="vertical" size={24} style={{ width: '100%' }}>
          <header
            style={{
              display: 'flex',
              flexWrap: 'wrap',
              alignItems: 'flex-end',
              justifyContent: 'space-between',
              gap: 16,
            }}
          >
            <div>
              <Typography.Title level={1} style={{ margin: 0 }}>
                {t("nav.overview")}
              </Typography.Title>
              <Typography.Text type="secondary">
                {t("dashboard.overviewSubtitle")}
              </Typography.Text>
            </div>
            <Space size={8} wrap>
              <Link
                href="/transfer"
                className="payu-focus-ring"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  minHeight: 40,
                  padding: '0 16px',
                  borderRadius: 9999,
                  border: '1px solid var(--ant-color-primary)',
                  background: 'var(--ant-color-primary)',
                  color: onPrimary,
                  fontWeight: 600,
                  fontSize: 14,
                }}
              >
                <ArrowRightLeft aria-hidden="true" style={{ width: 16, height: 16, marginRight: 8 }} />
                {t("dashboard.transfer")}
              </Link>
              <Link
                href="/statements"
                className="payu-focus-ring"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  minHeight: 40,
                  padding: '0 16px',
                  borderRadius: 9999,
                  border: '1px solid var(--ant-color-border-secondary)',
                  fontWeight: 600,
                  fontSize: 14,
                }}
              >
                <Download aria-hidden="true" style={{ width: 16, height: 16, marginRight: 8 }} />
                {t("nav.statements")}
              </Link>
            </Space>
          </header>
          <div>
            {balanceLoading ? (
              <Skeleton
                active
                title={false}
                paragraph={{ rows: 4 }}
                style={{ height: 256 }}
              />
            ) : (
              <BalanceCard
                balance={balance?.balance ?? "0"}
                income={cashFlow?.income}
                expense={cashFlow?.expenses}
                holderName={username}
              />
            )}
          </div>

          {/* Next actions — the three money moves, nothing else */}
          <QuickActions maxActions={4} />

          <Row gutter={[16, 16]}>
            <Col xs={24} lg={14}>
              <Card style={{ height: "100%" }}>
                <Space orientation="vertical" size={16} style={{ width: "100%" }}>
                  <div>
                    <Typography.Title level={3} style={{ margin: 0 }}>
                      {t("dashboard.cashFlowTitle")}
                    </Typography.Title>
                    <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                      {t("dashboard.cashFlowSubtitle")}
                    </Typography.Text>
                  </div>
                  {[
                    {
                      key: "income",
                      label: t("dashboard.income"),
                      value: incomeValue,
                      color: token.colorPrimary,
                    },
                    {
                      key: "expense",
                      label: t("dashboard.expense"),
                      value: expenseValue,
                      color: token.colorTextTertiary,
                    },
                  ].map((item) => (
                    <div key={item.key}>
                      <Row justify="space-between" align="middle">
                        <Typography.Text strong>{item.label}</Typography.Text>
                        <Typography.Text strong className="tabular-nums">
                          {formatCurrency(item.value)}
                        </Typography.Text>
                      </Row>
                      <div
                        style={{
                          height: 8,
                          borderRadius: 9999,
                          background: token.colorFillTertiary,
                          overflow: "hidden",
                          marginTop: 6,
                        }}
                      >
                        <div
                          className="payu-bar"
                          style={{
                            width: barsIn
                              ? `${Math.round((item.value / maxFlow) * 100)}%`
                              : "0%",
                            height: "100%",
                            background: item.color,
                          }}
                        />
                      </div>
                    </div>
                  ))}
                  <Row justify="space-between" align="middle">
                    <Typography.Text type="secondary">
                      {t("dashboard.netCashFlow")}
                    </Typography.Text>
                    <Typography.Text strong className="tabular-nums">
                      {formatCurrency(cashFlow?.netCashFlow ?? 0)}
                    </Typography.Text>
                  </Row>
                </Space>
              </Card>
            </Col>
            <Col xs={24} lg={10}>
              <Card style={{ height: "100%" }}>
                <Space orientation="vertical" size={16} style={{ width: "100%" }}>
                  <Row justify="space-between" align="top">
                    <div>
                      <Typography.Title level={3} style={{ margin: 0 }}>
                        {t("dashboard.expense")}
                      </Typography.Title>
                      <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                        {t("dashboard.last30Days")}
                      </Typography.Text>
                    </div>
                    <Tag>{monthLabel}</Tag>
                  </Row>
                  {spendingTrends?.categories?.length ? (
                    <Space orientation="vertical" size={12} style={{ width: "100%" }}>
                      {spendingTrends.categories.map((cat) => (
                        <div key={cat.category}>
                          <Row justify="space-between" align="middle">
                            <Typography.Text strong style={{ fontSize: 13 }}>
                              {cat.category}
                            </Typography.Text>
                            <Typography.Text
                              type="secondary"
                              style={{ fontSize: 13 }}
                            >
                              {cat.percentage}% · {formatCurrency(cat.amount)}
                            </Typography.Text>
                          </Row>
                          <Progress
                            percent={Math.round(cat.percentage)}
                            showInfo={false}
                            size="small"
                            strokeColor={token.colorPrimary}
                          />
                        </div>
                      ))}
                      <Row justify="space-between" align="middle">
                        <Typography.Text type="secondary">
                          {t("dashboard.total")}
                        </Typography.Text>
                        <Typography.Text strong className="tabular-nums">
                          {formatCurrency(spendingTrends.totalSpending)}
                        </Typography.Text>
                      </Row>
                    </Space>
                  ) : (
                    <Typography.Text type="secondary">
                      {t("dashboard.spendingEmpty")}
                    </Typography.Text>
                  )}
                </Space>
              </Card>
            </Col>
          </Row>
          {/* Ada yang aneh? — recent activity is the fraud check */}
          <TransferActivity />
        </Space>
      </div>
    </DashboardLayout>
  );
}
