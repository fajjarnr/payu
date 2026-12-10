"use client";

import React from "react";
import { useTranslations } from "next-intl";
import { ArrowUpRight, ArrowDownRight } from "@/components/icons";
import { Link } from "@/lib/navigation";
import VIPBadge from "@/components/personalization/VIPBadge";
import { Card, Col, Row, Skeleton, Space, Tag, Typography, theme } from "antd";
import { formatCurrency } from "@/lib/currency";
import { CARD_ART_GRADIENT, BRAND_PANEL_BG, BRAND_PANEL_FG, BRAND_PANEL_MUTED, LIME_ACCENT, ON_PRIMARY } from "@/theme/tokens";

const { Title, Text } = Typography;

interface BalanceCardProps {
  balance: string | number;
  percentage?: number;
  income?: string | number;
  expense?: string | number;
  incomeChange?: number;
  expenseChange?: number;
  netWorth?: number;
  netWorthChange?: number;
  currency?: string;
  isLoading?: boolean;
  holderName?: string;
}

export default function BalanceCard({
  balance,
  percentage,
  income,
  expense,
  incomeChange,
  expenseChange,
  netWorth,
  netWorthChange,
  currency = "Rp",
  isLoading = false,
  holderName,
}: BalanceCardProps) {
  const t = useTranslations("dashboard");
  const { token } = theme.useToken();
  const bcp47Locale = 'id-ID'; // Single-locale app (Indonesian only)

  if (isLoading) {
    return (
      <div data-testid="balance-card-skeleton">
        <Skeleton active title={false} paragraph={{ rows: 4 }} />
      </div>
    );
  }

  return (
    <Row gutter={[16, 16]} data-testid="balance-card">
      {/* Hero: primary balance (design span-8) */}
      <Col xs={24} xl={16}>
        <Card
          data-testid="primary-balance-card"
          style={{
            minHeight: 260,
            height: "100%",
            border: "none",
            background: BRAND_PANEL_BG,
          }}
          styles={{
            body: {
              height: "100%",
              display: "flex",
              flexDirection: "column",
              justifyContent: "space-between",
              gap: 24,
            },
          }}
        >
          <Row justify="space-between" align="top" wrap={false}>
            <Space orientation="vertical" size={4} style={{ minWidth: 0 }}>
              <Text strong style={{ fontSize: 13, color: BRAND_PANEL_MUTED }}>
                {t("primaryBalance")}
              </Text>
              <Text style={{ fontSize: 12, color: BRAND_PANEL_MUTED }}>
                {new Date().toLocaleDateString(bcp47Locale, {
                  day: "numeric",
                  month: "short",
                  year: "numeric",
                })}
              </Text>
            </Space>
            <Space size={8} align="center">
              <VIPBadge size="sm" variant="badge" />
              <div
                aria-hidden="true"
                style={{
                  width: 8,
                  height: 8,
                  borderRadius: "50%",
                  backgroundColor: LIME_ACCENT,
                }}
              />
            </Space>
          </Row>

          <Space orientation="vertical" size={12}>
            <Title
              level={2}
              style={{
                margin: 0,
                color: BRAND_PANEL_FG,
                fontVariantNumeric: "tabular-nums",
                overflowWrap: "break-word",
              }}
            >
              {formatCurrency(balance, {
                symbol: currency,
                locale: bcp47Locale,
              })}
            </Title>
            <Space size={12} align="center" wrap>
              {percentage != null ? (
                <span
                  style={{
                    display: "inline-flex",
                    alignItems: "center",
                    gap: 4,
                    padding: "2px 10px",
                    borderRadius: 9999,
                    background: "rgba(159, 232, 112, 0.16)",
                    color: LIME_ACCENT,
                    fontWeight: 600,
                    fontSize: 12,
                    fontVariantNumeric: "tabular-nums",
                  }}
                >
                  {percentage < 0 ? (
                    <ArrowDownRight style={{ width: 14, height: 14 }} />
                  ) : (
                    <ArrowUpRight style={{ width: 14, height: 14 }} />
                  )}
                  {percentage < 0 ? `${percentage}%` : `+${percentage}%`}
                </span>
              ) : (
                <Text strong style={{ color: BRAND_PANEL_MUTED }}>
                  --
                </Text>
              )}
              <Text
                style={{
                  fontSize: 12,
                  letterSpacing: "0.1em",
                  textTransform: "uppercase",
                  color: BRAND_PANEL_MUTED,
                }}
              >
                {t("growthFactor")}
              </Text>
            </Space>
            <Space size={8} wrap>
              <Link
                href="/transfer"
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  minHeight: 36,
                  padding: "0 14px",
                  borderRadius: 9999,
                  background: LIME_ACCENT,
                  color: ON_PRIMARY,
                  fontWeight: 600,
                  fontSize: 13,
                }}
              >
                {t("transfer")}
              </Link>
              <Link
                href="/bills?category=pulsa"
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  minHeight: 36,
                  padding: "0 14px",
                  borderRadius: 9999,
                  border: "1px solid rgba(232, 235, 230, 0.35)",
                  color: BRAND_PANEL_FG,
                  fontWeight: 600,
                  fontSize: 13,
                }}
              >
                {t("heroTopUp")}
              </Link>
              <Link
                href="/qris"
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  minHeight: 36,
                  padding: "0 14px",
                  borderRadius: 9999,
                  border: "1px solid rgba(232, 235, 230, 0.35)",
                  color: BRAND_PANEL_FG,
                  fontWeight: 600,
                  fontSize: 13,
                }}
              >
                {t("heroQris")}
              </Link>
            </Space>
          </Space>
        </Card>
      </Col>

      {/* Supporting art: debit card (design span-4) */}
      <Col xs={24} xl={8}>
        <Card
          style={{
            height: "100%",
            minHeight: 260,
            overflow: "hidden",
            position: "relative",
            border: "none",
            background: CARD_ART_GRADIENT,
          }}
          styles={{
            body: {
              padding: 24,
              height: "100%",
              minHeight: 212,
              display: "flex",
              flexDirection: "column",
              justifyContent: "space-between",
            },
          }}
        >
          <Row justify="space-between" align="top">
            <Space size={8} align="center">
              <div
                style={{
                  width: 40,
                  height: 40,
                  borderRadius: 12,
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "center",
                  backgroundColor: "rgba(255, 255, 255, 0.2)",
                  border: "1px solid rgba(255, 255, 255, 0.2)",
                  color: "var(--ant-color-text-light-solid)",
                  fontSize: 20,
                  fontWeight: 700,
                }}
              >
                U
              </div>
              <Text
                strong
                style={{
                  fontSize: 20,
                  color: "var(--ant-color-text-light-solid)",
                }}
              >
                PayU
              </Text>
            </Space>
            <Text
              strong
              style={{
                fontSize: 12,
                letterSpacing: "0.1em",
                color: "var(--ant-color-text-light-solid)",
                backgroundColor: "rgba(255, 255, 255, 0.1)",
                border: "1px solid rgba(255, 255, 255, 0.1)",
                borderRadius: token.borderRadius,
                padding: "4px 12px",
              }}
            >
              {t("debit")}
            </Text>
          </Row>

          <Space orientation="vertical" size={16} style={{ width: "100%" }}>
            <Text
              strong
              style={{
                fontSize: 18,
                letterSpacing: "0.1em",
                fontFamily: "ui-monospace, monospace",
                color: "var(--ant-color-text-light-solid)",
              }}
            >
              4829 •••• •••• 1928
            </Text>
            <Row justify="space-between" align="bottom">
              <Space orientation="vertical" size={4} style={{ minWidth: 0 }}>
                <Text
                  strong
                  style={{
                    fontSize: 12,
                    letterSpacing: "0.1em",
                    textTransform: "uppercase",
                    color: "var(--ant-color-text-light-solid)",
                  }}
                >
                  {t("cardHolder")}
                </Text>
                <Text
                  strong
                  ellipsis
                  style={{
                    fontSize: 14,
                    letterSpacing: "0.1em",
                    textTransform: "uppercase",
                    color: "var(--ant-color-text-light-solid)",
                  }}
                >
                  {holderName || t("cardHolderName")}
                </Text>
              </Space>
              <Space orientation="vertical" size={4}>
                <Text
                  strong
                  style={{
                    fontSize: 12,
                    letterSpacing: "0.1em",
                    textTransform: "uppercase",
                    color: "var(--ant-color-text-light-solid)",
                  }}
                >
                  {t("validThru")}
                </Text>
                <Text
                  strong
                  style={{
                    fontSize: 14,
                    letterSpacing: "0.1em",
                    color: "var(--ant-color-text-light-solid)",
                  }}
                >
                  07/28
                </Text>
              </Space>
              <div style={{ display: "flex", flexShrink: 0 }}>
                <div
                  style={{
                    width: 32,
                    height: 32,
                    borderRadius: "50%",
                    backgroundColor: "rgba(255, 255, 255, 0.45)",
                    border: "1px solid rgba(255, 255, 255, 0.2)",
                  }}
                />
                <div
                  style={{
                    width: 32,
                    height: 32,
                    borderRadius: "50%",
                    backgroundColor: "rgba(255, 255, 255, 0.25)",
                    border: "1px solid rgba(255, 255, 255, 0.2)",
                    marginLeft: -10,
                  }}
                />
              </div>
            </Row>
          </Space>
        </Card>
      </Col>

      {/* Three stat cards (design span-4 each) */}
      <Col xs={24} md={8}>
        <SummaryItem
          data-testid="income-card"
          label={t("income")}
          amount={income ?? 0}
          change={incomeChange ?? 0}
          isPositive={true}
          currency={currency}
          bcp47Locale={bcp47Locale}
        />
      </Col>
      <Col xs={24} md={8}>
        <SummaryItem
          data-testid="expense-card"
          label={t("expense")}
          amount={expense ?? 0}
          change={expenseChange ?? 0}
          isPositive={false}
          currency={currency}
          bcp47Locale={bcp47Locale}
        />
      </Col>
      <Col xs={24} md={8}>
        <Card data-testid="net-worth-card" style={{ height: "100%" }}>
          <Space orientation="vertical" size={16} style={{ width: "100%" }}>
            <Row justify="space-between" align="middle">
              <Text
                type="secondary"
                strong
                style={{
                  fontSize: 12,
                  letterSpacing: "0.1em",
                  textTransform: "uppercase",
                }}
              >
                {t("netWorth")}
              </Text>
              <div
                style={{
                  width: 40,
                  height: 40,
                  borderRadius: 12,
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "center",
                  backgroundColor: "var(--ant-color-primary-bg)",
                  color: "var(--ant-color-primary-text)",
                  border: "1px solid var(--ant-color-primary-border)",
                }}
              >
                <ArrowUpRight style={{ width: 20, height: 20 }} />
              </div>
            </Row>

            <Space orientation="vertical" size={8}>
              <Title
                level={4}
                style={{
                  margin: 0,
                  fontVariantNumeric: "tabular-nums",
                  overflowWrap: "break-word",
                }}
              >
                {formatCurrency(netWorth ?? 0, {
                  symbol: currency,
                  locale: bcp47Locale,
                })}
              </Title>
              <Space size={8} align="center">
                {netWorthChange != null ? (
                  // AA: success-text-active/error carry the 12px delta
                  // instead of the 2.00:1 primary fill color.
                  <Space size={4} align="center">
                    {netWorthChange < 0 ? (
                      <ArrowDownRight
                        style={{
                          width: 14,
                          height: 14,
                          color: "var(--ant-color-error)",
                        }}
                      />
                    ) : (
                      <ArrowUpRight
                        style={{
                          width: 14,
                          height: 14,
                          color: "var(--ant-color-success-text-active)",
                        }}
                      />
                    )}
                    <Text
                      strong
                      style={{
                        fontSize: 12,
                        color:
                          netWorthChange < 0
                            ? "var(--ant-color-error)"
                            : "var(--ant-color-success-text-active)",
                      }}
                    >
                      {netWorthChange < 0
                        ? `${netWorthChange}%`
                        : `+${netWorthChange}%`}
                    </Text>
                  </Space>
                ) : (
                  <Text type="secondary" strong style={{ fontSize: 12 }}>
                    --
                  </Text>
                )}
                <Text
                  type="secondary"
                  strong
                  style={{
                    fontSize: 12,
                    letterSpacing: "0.1em",
                    textTransform: "uppercase",
                  }}
                >
                  {t("totalGrowth")}
                </Text>
              </Space>
            </Space>
          </Space>
        </Card>
      </Col>
    </Row>
  );
}

interface SummaryItemProps {
  label: string;
  amount: string | number;
  change: number;
  isPositive: boolean;
  currency: string;
  bcp47Locale: string;
  "data-testid"?: string;
}

function SummaryItem({
  label,
  amount,
  change,
  isPositive,
  currency,
  bcp47Locale,
  "data-testid": testId,
}: SummaryItemProps) {
  const t = useTranslations("dashboard");
  return (
    <Card data-testid={testId} style={{ height: "100%" }}>
      <Space orientation="vertical" size={16} style={{ width: "100%" }}>
        <Row justify="space-between" align="middle">
          <Text
            type="secondary"
            strong
            style={{
              fontSize: 12,
              letterSpacing: "0.1em",
              textTransform: "uppercase",
            }}
          >
            {label}
          </Text>
          <div
            style={{
              width: 40,
              height: 40,
              borderRadius: 12,
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              flexShrink: 0,
              backgroundColor: isPositive
                ? "var(--ant-color-success-bg)"
                : "var(--ant-color-error-bg)",
              color: isPositive
                ? "var(--ant-color-success-text)"
                : "var(--ant-color-error)",
            }}
          >
            {isPositive ? (
              <ArrowUpRight style={{ width: 20, height: 20 }} />
            ) : (
              <ArrowDownRight style={{ width: 20, height: 20 }} />
            )}
          </div>
        </Row>

        <Space orientation="vertical" size={8}>
          <Title
            level={3}
            style={{ margin: 0, fontVariantNumeric: "tabular-nums" }}
          >
            {formatCurrency(amount, { symbol: currency, locale: bcp47Locale })}
          </Title>
          <Space size={8} align="center">
            <Tag variant="filled" color={isPositive ? "success" : "error"}>
              {isPositive ? "+" : ""}
              {change}%
            </Tag>
            <Text
              type="secondary"
              strong
              style={{
                fontSize: 12,
                letterSpacing: "0.1em",
                textTransform: "uppercase",
              }}
            >
              {t("thisMonth")}
            </Text>
          </Space>
        </Space>
      </Space>
    </Card>
  );
}
