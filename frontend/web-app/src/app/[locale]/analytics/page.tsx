"use client";

/* eslint-disable no-restricted-syntax -- display percentage uses Number for chart width, not Money arithmetic (ADR-0047 display only) */

import dynamic from "next/dynamic";
import { useTranslations } from "next-intl";
import React from "react";
import DashboardLayout from "@/components/DashboardLayout";
import { Link } from "@/lib/navigation";
import {
  TrendingUp,
  TrendingDown,
  Calendar,
  ArrowUpRight,
  Activity,
  Wifi,
  WifiOff,
  Download,
} from "@/components/icons";
import { useAnalyticsWebSocket, useCashFlow, useSpendingTrends, useUserMetrics } from "@/hooks";
import { useAuthStore, useUIStore } from "@/stores";
import { chartPalette } from "@/lib/chart-palette";
const Column = dynamic(
  () => import("@ant-design/plots").then((m) => m.Column),
  { ssr: false },
);
const Pie = dynamic(() => import("@ant-design/plots").then((m) => m.Pie), {
  ssr: false,
});
import { Button, Card, Space, Row, Col, Typography, Tag, Segmented, theme } from "antd";
import { formatCurrency } from "@/lib/currency";
import { SkipLink } from "@/lib/a11y";

export default function AnalyticsPage() {
  const t = useTranslations("analytics");
  const accountId = useAuthStore((state) => state.accountId);
  const isDark = useUIStore((state) => state.theme) === "dark";
  const { token } = theme.useToken();
  // FE-AUDIT-006: analytics events are keyed by account_id (backend BUG-AUTH-013),
  // so queries must use accountId — Keycloak sub returns zero rows.
  const { analytics, isConnected } = useAnalyticsWebSocket(
    accountId || undefined,
  );
  const { data: cashFlow } = useCashFlow(accountId || undefined);
  const { data: trends } = useSpendingTrends(accountId || undefined);
  const { data: metrics } = useUserMetrics(accountId || undefined);

  // REST baseline: the WS feed is enhancement-only (it may never connect —
  // no WS proxy exists in this environment), so seed the page from REST.
  // Live WS data takes precedence when present.
  // Canvas-rendered charts cannot resolve CSS var() colors, so the palette is
  // explicit and theme-aware (src/lib/chart-palette.ts, measured per surface).
  const palette = chartPalette(isDark);
  const restData =
    cashFlow || trends
      ? {
          totalIncome: cashFlow?.income ?? 0,
          totalExpenses: cashFlow?.expenses ?? trends?.totalSpending ?? 0,
          monthlySavings: cashFlow?.netCashFlow ?? 0,
          investmentRoi: 0,
          incomeChange: 0,
          expenseChange: 0,
          savingsChange: 0,
          roiChange: 0,
          spendingBreakdown: (
            trends?.categories ??
            cashFlow?.expensesByCategory ??
            []
          ).map((c, i) => ({
            label: c.category,
            amount: c.amount,
            percentage: c.percentage,
            color: palette.series[i % palette.series.length],
          })),
        }
      : null;

  // The hooks query a fixed 30-day window; label the window that was actually
  // queried instead of a hardcoded month name.
  const periodLabel = t("last30Days");
  // BUG-FE-062: Replace hardcoded fallback data with zeros/empty state
  const analyticsData = analytics ??
    restData ?? {
      totalIncome: 0,
      totalExpenses: 0,
      monthlySavings: 0,
      investmentRoi: 0,
      incomeChange: 0,
      expenseChange: 0,
      savingsChange: 0,
      roiChange: 0,
      spendingBreakdown: [] as {
        label: string;
        amount: number;
        percentage: number;
        color: string;
      }[],
    };
  // ponytail: Money string HALF_EVEN 4 preferred, number legacy — chart coerces via Number()
  const trajectoryData: {
    day: string;
    masuk: number | string;
    keluar: number | string;
  }[] = (analytics?.trajectoryData ?? []) as {
    day: string;
    masuk: number | string;
    keluar: number | string;
  }[];

  const incomeForRatio = Number(analyticsData.totalIncome);
  const savingsRatio =
    incomeForRatio > 0
      ? Math.round((Number(analyticsData.monthlySavings) / incomeForRatio) * 100)
      : 0;
  const merchants = trends?.topMerchants ?? [];
  const breakdownData = analyticsData.spendingBreakdown.map((cat, i) => ({
    name: cat.label,
    value: cat.amount,
    fill: palette.series[i % palette.series.length],
  }));

  return (
    <DashboardLayout>
      <SkipLink />
      <Space orientation="vertical" size={24} style={{ width: "100%" }}>
        <Row justify="space-between" align="bottom">
          <div>
            <Typography.Title level={1} style={{ marginBottom: 0 }}>
              {t("title")}
            </Typography.Title>
            <Typography.Text type="secondary">{t("subtitle")}</Typography.Text>
          </div>
          <Space size={16}>
            <Button
              href="/statements"
              icon={<Download style={{ width: 16, height: 16 }} />}
            >
              {t("download")}
            </Button>
            <Tag color={isConnected ? "success" : "default"}>
              {isConnected ? (
                <Wifi style={{ width: 16, height: 16 }} />
              ) : (
                <WifiOff style={{ width: 16, height: 16 }} />
              )}
              <Typography.Text strong>
                {isConnected ? t("liveUpdate") : t("offline")}
              </Typography.Text>
            </Tag>
            <Tag variant="filled">
              <Calendar style={{ width: 16, height: 16 }} /> {periodLabel}
            </Tag>
          </Space>
        </Row>

        <Row gutter={[16, 16]}>
          {[
            {
              label: t("totalExpenses"),
              amount: analyticsData.totalExpenses,
              change: analyticsData.expenseChange,
              isPos: false,
              icon: TrendingDown,
              format: "currency",
              foot: t("vsPreviousPeriod"),
            },
            {
              label: t("totalIncome"),
              amount: analyticsData.totalIncome,
              change: analyticsData.incomeChange,
              isPos: true,
              icon: TrendingUp,
              format: "currency",
              foot: t("vsPreviousPeriod"),
            },
            {
              label: t("savingsRatio"),
              amount: savingsRatio,
              change: analyticsData.savingsChange,
              isPos: true,
              icon: Activity,
              format: "percent",
              foot: t("fromIncome"),
            },
            {
              label: t("transactionsLabel"),
              amount: metrics?.totalTransactions ?? 0,
              change: 0,
              isPos: true,
              icon: ArrowUpRight,
              format: "count",
              foot: t("thisMonth"),
            },
          ].map((stat, i) => (
            <Col xs={24} sm={12} lg={6} key={i}>
              <Card
                style={{ height: "100%", borderRadius: 24 }}
                styles={{ body: { padding: "18px 20px" } }}
              >
                <Row justify="space-between" align="middle">
                  <Typography.Text
                    strong
                    style={{
                      fontSize: 13,
                      fontWeight: 500,
                      color: token.colorTextSecondary,
                    }}
                  >
                    {stat.label}
                  </Typography.Text>
                  <span
                    style={{
                      width: 34,
                      height: 34,
                      borderRadius: 12,
                      display: "grid",
                      placeItems: "center",
                      flexShrink: 0,
                      background: stat.isPos
                        ? token.colorPrimaryBg
                        : token.colorErrorBg,
                      color: stat.isPos
                        ? token.colorPrimaryText
                        : token.colorError,
                    }}
                  >
                    <stat.icon style={{ width: 18, height: 18 }} />
                  </span>
                </Row>
                <Typography.Title
                  level={2}
                  style={{
                    margin: "12px 0 6px",
                    fontVariantNumeric: "tabular-nums",
                  }}
                >
                  {stat.format === "currency"
                    ? formatCurrency(stat.amount)
                    : stat.format === "percent"
                      ? `${stat.amount}%`
                      : stat.amount}
                </Typography.Title>
                <Space size={8} align="center">
                  {stat.change !== 0 && (
                    <Tag color={stat.isPos ? "success" : "error"}>
                      {stat.change > 0 ? "+" : ""}
                      {stat.change}%
                    </Tag>
                  )}
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    {stat.foot}
                  </Typography.Text>
                </Space>
              </Card>
            </Col>
          ))}
        </Row>

        <Row gutter={[16, 16]}>
          <Col xs={24} md={12} lg={16}>
            <Card>
              <Row justify="space-between" align="middle">
                <div>
                  <Typography.Title level={2} style={{ marginBottom: 0 }}>
                    {t("spendingTrajectory")}
                  </Typography.Title>
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    {t("cashFlowAnalysis")}
                  </Typography.Text>
                </div>
                <Space size={16}>
                  <Segmented
                    size="small"
                    defaultValue="30d"
                    options={[
                      { label: t("range30Days"), value: "30d" },
                      { label: t("rangeWeekly"), value: "7d", disabled: true },
                    ]}
                  />
                  <Tag color="success">
                    <div
                      style={{
                        width: 8,
                        height: 8,
                        borderRadius: "50%",
                        backgroundColor: token.colorPrimary,
                        display: "inline-block",
                        marginRight: 8,
                      }}
                    />
                    <Typography.Text strong style={{ fontSize: 12 }}>
                      {t("inflow")}
                    </Typography.Text>
                  </Tag>
                  <Tag>
                    <div
                      style={{
                        width: 8,
                        height: 8,
                        borderRadius: "50%",
                        backgroundColor: token.colorTextTertiary,
                        display: "inline-block",
                        marginRight: 8,
                      }}
                    />
                    <Typography.Text strong style={{ fontSize: 12 }}>
                      {t("outflow")}
                    </Typography.Text>
                  </Tag>
                </Space>
              </Row>

              <div style={{ height: 400, marginTop: 24 }}>
                <Column
                  data={trajectoryData.flatMap((d) => [
                    { day: d.day, type: t("inflow"), amount: Number(d.masuk) },
                    {
                      day: d.day,
                      type: t("outflow"),
                      amount: Number(d.keluar),
                    },
                  ])}
                  xField="day"
                  yField="amount"
                  colorField="type"
                  group={true}
                  scale={{ color: { range: [palette.series[0], palette.secondary] } }}
                  style={{
                    radiusTopLeft: 4,
                    radiusTopRight: 4,
                    maxWidth: 32,
                  }}
                  axis={{
                    x: {
                      title: false,
                      labelFill: palette.axisLabel,
                      labelFontSize: 12,
                      labelFontWeight: 600,
                    },
                    y: false,
                  }}
                  label={false}
                />
              </div>
            </Card>
          </Col>

          <Col xs={24} md={12} lg={8}>
            <Card>
              <Typography.Title level={2} style={{ marginBottom: 0 }}>
                {t("spendingBreakdown")}
              </Typography.Title>

              <div
                style={{
                  position: "relative",
                  aspectRatio: "1",
                  marginTop: 32,
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "center",
                }}
              >
                <div style={{ width: "100%", height: "100%" }}>
                  <Pie
                    data={breakdownData.map((d) => ({
                      name: d.name,
                      value: Number(d.value),
                    }))}
                    angleField="value"
                    colorField="name"
                    scale={{
                      color: { range: breakdownData.map((d) => d.fill) },
                    }}
                    innerRadius={0.65}
                    style={{ lineWidth: 4, stroke: palette.stroke }}
                    legend={false}
                    label={false}
                  />
                </div>
                <div
                  style={{
                    position: "absolute",
                    inset: 0,
                    display: "flex",
                    flexDirection: "column",
                    alignItems: "center",
                    justifyContent: "center",
                    pointerEvents: "none",
                  }}
                >
                  <Typography.Text
                    strong
                    style={{ fontSize: 12, letterSpacing: "0.1em" }}
                  >
                    {t("totalSpending")}
                  </Typography.Text>
                  <Typography.Title
                    level={3}
                    style={{ marginBottom: 0, fontVariantNumeric: "tabular-nums" }}
                  >
                    {formatCurrency(analyticsData.totalExpenses, { compact: true })}
                  </Typography.Title>
                </div>
              </div>

              <Space orientation="vertical" size={16} style={{ marginTop: 32 }}>
                {analyticsData.spendingBreakdown.map((cat, i) => (
                  <Row key={i} justify="space-between" align="middle">
                    <Space size={16}>
                      <div
                        style={{
                          width: 12,
                          height: 12,
                          borderRadius: "50%",
                          backgroundColor: cat.color,
                        }}
                      />
                      <Typography.Text
                        strong
                        style={{ fontSize: 12, letterSpacing: "0.1em" }}
                      >
                        {cat.label}
                      </Typography.Text>
                    </Space>
                    <div style={{ textAlign: "right" }}>
                      <Typography.Text
                        strong
                        style={{ fontSize: 12, fontVariantNumeric: "tabular-nums" }}
                      >
                        {formatCurrency(cat.amount, { compact: true })}
                      </Typography.Text>
                      <Typography.Text
                        type="secondary"
                        style={{ fontSize: 12, marginLeft: 4 }}
                      >
                        ({cat.percentage}%)
                      </Typography.Text>
                    </div>
                  </Row>
                ))}
              </Space>
            </Card>
          </Col>
        </Row>

        <Card style={{ borderRadius: 24 }}>
          <Row justify="space-between" align="middle" style={{ marginBottom: 16 }}>
            <div>
              <Typography.Title level={2} style={{ margin: 0 }}>
                {t("categories")}
              </Typography.Title>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {t("comparedToLastMonth")}
              </Typography.Text>
            </div>
          </Row>
          <Space orientation="vertical" size={14} style={{ width: "100%" }}>
            {analyticsData.spendingBreakdown.map((cat, i) => (
              <div key={i}>
                <Row justify="space-between" align="middle">
                  <Typography.Text strong style={{ fontSize: 13 }}>
                    {cat.label}
                  </Typography.Text>
                  <Typography.Text
                    type="secondary"
                    style={{ fontSize: 13, fontVariantNumeric: "tabular-nums" }}
                  >
                    {formatCurrency(cat.amount, { compact: true })} ·{" "}
                    {cat.percentage}%
                  </Typography.Text>
                </Row>
                <div
                  role="progressbar"
                  aria-valuenow={cat.percentage}
                  aria-valuemin={0}
                  aria-valuemax={100}
                  aria-label={cat.label}
                  style={{
                    height: 8,
                    borderRadius: 9999,
                    background: token.colorFillTertiary,
                    overflow: "hidden",
                    marginTop: 6,
                  }}
                >
                  <div
                    style={{
                      width: `${cat.percentage}%`,
                      height: "100%",
                      background: cat.color,
                    }}
                  />
                </div>
              </div>
            ))}
          </Space>
        </Card>

        <Card style={{ borderRadius: 24 }}>
          <Row justify="space-between" align="middle" style={{ marginBottom: 16 }}>
            <div>
              <Typography.Title level={2} style={{ margin: 0 }}>
                {t("topMerchants")}
              </Typography.Title>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {t("byVolume")}
              </Typography.Text>
            </div>
          </Row>
          {merchants.length > 0 ? (
            <Space orientation="vertical" size={12} style={{ width: "100%" }}>
              <Row justify="space-between" align="middle">
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  {t("merchant")}
                </Typography.Text>
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  {t("transactionsLabel")}
                </Typography.Text>
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  {t("total")}
                </Typography.Text>
              </Row>
              {merchants.map((merchant, index) => (
                <Row key={index} justify="space-between" align="middle" wrap={false}>
                  <Typography.Text strong ellipsis style={{ maxWidth: 160 }}>
                    {String(merchant.merchant_id ?? "-")}
                  </Typography.Text>
                  <Typography.Text>
                    {String(merchant.transaction_count ?? 0)}
                  </Typography.Text>
                  <Typography.Text strong className="tabular-nums">
                    {formatCurrency(
                      (merchant.total_amount as string | number) ?? 0,
                    )}
                  </Typography.Text>
                </Row>
              ))}
            </Space>
          ) : (
            <Typography.Text type="secondary">
              {t("merchantsEmpty")}
            </Typography.Text>
          )}
        </Card>

        {trends?.monthOverMonthChange != null && (
          <Card
            style={{
              borderRadius: 24,
              background: token.colorPrimaryBg,
              borderColor: token.colorPrimaryBorder,
            }}
          >
            <Typography.Text>
              <strong>Insight:</strong>{" "}
              {t("insight", {
                direction:
                  trends.monthOverMonthChange <= 0
                    ? t("insightDown")
                    : t("insightUp"),
                change: Math.abs(trends.monthOverMonthChange),
              })}
            </Typography.Text>
          </Card>
        )}

        <Card>
          <Row gutter={[16, 16]} align="middle" justify="space-between">
            <div>
              <Typography.Title level={2} style={{ marginBottom: 0 }}>
                {t("savingsCtaTitle")}
              </Typography.Title>
              <Typography.Text type="secondary">
                {t("savingsCtaPrefix")}{" "}
                <Typography.Text strong style={{ color: token.colorPrimaryText }}>
                  {formatCurrency(2500000)}
                </Typography.Text>{" "}
                {t("savingsCtaSuffix")}
              </Typography.Text>
            </div>
            <Link href="/transactions">
              <Button type="primary">{t("applyOptimization")}</Button>
            </Link>
          </Row>
        </Card>
      </Space>
    </DashboardLayout>
  );
}
