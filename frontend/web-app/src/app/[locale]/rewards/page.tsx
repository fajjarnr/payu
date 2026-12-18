"use client";

import React from "react";
import { flushSync } from "react-dom";
import { useTranslations } from "next-intl";
import type { CSSProperties } from "react";
import DashboardLayout from "@/components/DashboardLayout";
import { useAnimatedMoney, useAnimatedNumber, withViewTransition } from "@/lib/motion";
import { notify as toast } from "@/lib/notify";
import {
  Gift,
  Coins,
  DollarSign,
  Share2,
  TrendingUp,
  Copy,
  ArrowRight,
  Trophy,
  CheckCircle,
  Award,
  Calendar,
  Zap,
  History,
  Clock,
} from "@/components/icons";
import {
  Button,
  Card,
  Col,
  Empty,
  Row,
  Space,
  Tabs,
  Tag,
  Typography,
} from "antd";
import {
  useLoyaltyBalance,
  useCashbacks,
  useReferralSummary,
  useActivePromotions,
} from "@/hooks";
import {
  addCurrency,
  asMoney,
  formatCurrency,
} from "@/lib/currency";
import { useAuthStore } from "@/stores/authStore";
import { INK_SURFACE, LIME_ACCENT, ON_PRIMARY, SAGE_ON_INK } from "@/theme/tokens";
import type {
  LoyaltyBalanceResponse,
  Cashback,
  ReferralSummaryResponse,
  Promotion,
} from "@/services/PromotionService";
const labelStyle: CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  color: "var(--ant-color-text-secondary)",
  textTransform: "uppercase",
  letterSpacing: "0.1em",
};

const lightLabelStyle: CSSProperties = {
  ...labelStyle,
  color: "rgba(255, 255, 255, 0.6)",
};

// Labels on the lime gradient cards: white is 1.47:1 there, ink is 13.05:1.
const onLimeLabelStyle: CSSProperties = {
  ...labelStyle,
  color: ON_PRIMARY,
};

const iconBoxStyle = (
  size: number,
  backgroundColor: string,
): CSSProperties => ({
  width: size,
  height: size,
  borderRadius: 24,
  backgroundColor,
  display: "flex",
  alignItems: "center",
  justifyContent: "center",
  flexShrink: 0,
});

export default function RewardsPage() {
  const t = useTranslations("rewards");
  const { accountId } = useAuthStore();
  const acctId = accountId ?? "";
  const { data: loyaltyData } = useLoyaltyBalance(acctId);
  const { data: cashbackData } = useCashbacks(acctId);
  const { data: referralData } = useReferralSummary(acctId);
  const { data: promotionsData } = useActivePromotions();

  // BUG-FE-023: Use real data with skeleton/empty state instead of hardcoded fake data
  const loyaltyBalance = loyaltyData as LoyaltyBalanceResponse | undefined;
  const loyaltyStats = {
    totalEarned: loyaltyBalance?.totalEarned ?? 0,
    totalRedeemed: loyaltyBalance?.totalRedeemed ?? 0,
    currentBalance: loyaltyBalance?.currentBalance ?? 0,
    pointsExpiring: loyaltyBalance?.pointsExpiring ?? 0,
    expiryDate: loyaltyBalance?.expiryDate ?? "-",
  };

  const recentPoints: Array<{
    id: number;
    type: string;
    points: number;
    description: string;
    date: string;
  }> = [];

  const cashbackList = (cashbackData ?? []) as Cashback[];
  const cashbackHistory = cashbackList.map((cb) => ({
    id: cb.id,
    merchant: cb.merchantName ?? "",
    amount: cb.amount,
    status: cb.status.toLowerCase(),
    date: cb.createdAt,
    description: cb.referenceId,
  }));

  const cashbackCredited = cashbackHistory
    .filter((cb) => cb.status === "credited")
    .reduce((sum, cb) => addCurrency(sum, cb.amount), asMoney("0"));
  const cashbackPending = cashbackHistory
    .filter((cb) => cb.status === "pending")
    .reduce((sum, cb) => addCurrency(sum, cb.amount), asMoney("0"));
  const cashbackTotal = addCurrency(cashbackCredited, cashbackPending);

  const animatedPoints = Math.round(useAnimatedNumber(loyaltyStats.currentBalance));
  const animatedEarned = Math.round(useAnimatedNumber(loyaltyStats.totalEarned));
  const animatedRedeemed = Math.round(useAnimatedNumber(loyaltyStats.totalRedeemed));
  const animatedCashbackTotal = useAnimatedMoney(String(cashbackTotal), {
    fromZero: true,
  });
  const animatedCashbackCredited = useAnimatedMoney(String(cashbackCredited), {
    fromZero: true,
  });
  const animatedCashbackPending = useAnimatedMoney(String(cashbackPending), {
    fromZero: true,
  });

  const referralSummary = referralData as ReferralSummaryResponse | undefined;
  const referralCode = referralSummary?.referralCode?.trim() ?? "";
  const referralStats = {
    code: referralCode || "-",
    totalReferrals: referralSummary?.totalReferrals ?? 0,
    completedReferrals: referralSummary?.completedReferrals ?? 0,
    pendingReferrals: referralSummary?.pendingReferrals ?? 0,
    rewardPerReferral: 0,
    totalEarnings: referralSummary?.totalEarnings ?? 0,
  };

  const copiedTimerRef = React.useRef<number | null>(null);
  React.useEffect(
    () => () => {
      if (copiedTimerRef.current !== null) window.clearTimeout(copiedTimerRef.current);
    },
    [],
  );

  const handleCopyReferralCode = async () => {
    if (!referralCode) return;
    try {
      await navigator.clipboard.writeText(referralCode);
      toast.success(t("referralCodeCopied"));
      if (copiedTimerRef.current !== null) window.clearTimeout(copiedTimerRef.current);
      setCopied(true);
      copiedTimerRef.current = window.setTimeout(() => {
        setCopied(false);
        copiedTimerRef.current = null;
      }, 2000);
    } catch {
      toast.error(t("referralCodeCopyFailed"));
    }
  };

  const handleShareReferral = async () => {
    if (!referralCode) return;
    const referralLink = `${window.location.origin}/onboarding?ref=${encodeURIComponent(referralCode)}`;
    try {
      if (typeof navigator !== "undefined" && navigator.share) {
        await navigator.share({
          title: "PayU",
          text: t("shareReferralText"),
          url: referralLink,
        });
        return;
      }
      await navigator.clipboard.writeText(referralLink);
      toast.success(t("referralLinkCopied"));
    } catch {
      // User dismissed the share sheet; nothing to report.
    }
  };

  const promotionsList = (promotionsData ?? []) as Promotion[];
  const activePromotions = promotionsList.map((p) => ({
    id: p.id,
    name: p.name,
    description: p.description,
    type: p.type,
    value: String(p.value),
    endDate: p.endDate,
  }));

  const earnMethods: Array<{
    Icon: typeof Zap;
    title: string;
    description: string;
  }> = [
    {
      Icon: Zap,
      title: t("earnRoutineTitle"),
      description: t("earnRoutineDescription"),
    },
    {
      Icon: Calendar,
      title: t("earnDailyTitle"),
      description: t("earnDailyDescription"),
    },
    {
      Icon: Share2,
      title: t("earnReferralTitle"),
      description: t("earnReferralDescription"),
    },
    {
      Icon: Award,
      title: t("earnEventTitle"),
      description: t("earnEventDescription"),
    },
  ];

  const referralSummaryRows: Array<{
    Icon: typeof CheckCircle;
    iconColor: string;
    iconBg: string;
    title: string;
    description: string;
  }> = [
    {
      Icon: CheckCircle,
      iconColor: "var(--ant-color-primary-text)",
      iconBg: "var(--ant-color-primary-bg)",
      title: t("joinedSuccessfully"),
      description: t("joinedDescription", {
        count: referralStats.completedReferrals,
      }),
    },
    {
      Icon: Clock,
      iconColor: "var(--ant-color-warning-text)",
      iconBg: "var(--ant-color-warning-bg)",
      title: t("pendingTitle"),
      description: t("pendingDescription", {
        count: referralStats.pendingReferrals,
      }),
    },
    {
      Icon: Trophy,
      iconColor: "var(--ant-color-success-text)",
      iconBg: "var(--ant-color-success-bg)",
      title: t("earningsTitle"),
      description: t("earningsDescription", {
        points: referralStats.totalEarnings.toLocaleString("id-ID"),
      }),
    },
  ];

  const [activeTab, setActiveTab] = React.useState("points");
  const [copied, setCopied] = React.useState(false);
  const switchTab = (key: string) => {
    withViewTransition(() => flushSync(() => setActiveTab(key)));
  };

  return (
    <DashboardLayout>
      <Space orientation="vertical" size={24} style={{ width: "100%" }}>
        <Space orientation="vertical" size={4}>
          <Typography.Title level={1} style={{ margin: 0 }}>
            {t("title")}
          </Typography.Title>
          <Typography.Text type="secondary">{t("subtitle")}</Typography.Text>
        </Space>
        <Tabs
          activeKey={activeTab}
          onChange={(key) => switchTab(String(key))}
          items={[
            {
              key: "points",
              // A plain label keeps antd's tab markup accessible: with a
              // custom node the role="tab" lands on a nested element and the
              // tablist has no direct tab children (axe aria-required-children).
              label: t("pointsTab"),
              children: (
                <Space
                  orientation="vertical"
                  size={24}
                  style={{ width: "100%", viewTransitionName: "rewards-panel" }}
                >
                  <Row gutter={[24, 24]}>
                    <Col xs={24} lg={14}>
                      <Card
                        style={{
                          borderRadius: 24,
                          background: LIME_ACCENT,
                          border: "none",
                          position: "relative",
                          overflow: "hidden",
                        }}
                        styles={{ body: { padding: 24 } }}
                      >
                        <Space
                          orientation="vertical"
                          size={24}
                          style={{
                            width: "100%",
                            position: "relative",
                            zIndex: 1,
                          }}
                        >
                          <Typography.Text
                            strong
                            style={{ ...onLimeLabelStyle, display: "block" }}
                          >
                            {t("program")}
                          </Typography.Text>
                          <Space size={12} align="start">
                            <div
                              style={iconBoxStyle(
                                48,
                                "rgba(14, 15, 12, 0.08)",
                              )}
                            >
                              <Coins
                                style={{
                                  width: 24,
                                  height: 24,
                                  color: ON_PRIMARY,
                                }}
                              />
                            </div>
                            <Space orientation="vertical" size={0}>
                              <Typography.Text
                                strong
                                style={{ ...onLimeLabelStyle, display: "block" }}
                              >
                                {t("pointsBalance")}
                              </Typography.Text>
                              <Typography.Title
                                level={2}
                                style={{
                                  margin: 0,
                                  color: ON_PRIMARY,
                                }}
                              >
                                <span aria-hidden="true">
                                  {animatedPoints.toLocaleString("id-ID")}
                                </span>
                                <span className="sr-only">
                                  {loyaltyStats.currentBalance.toLocaleString("id-ID")}
                                </span>
                              </Typography.Title>
                            </Space>
                          </Space>
                          <Typography.Text
                            style={{
                              color: ON_PRIMARY,
                              fontSize: 14,
                            }}
                          >
                            {t("redeemPointsHint")}
                          </Typography.Text>
                          <Button
                            onClick={() => switchTab("cashback")}
                            style={{ background: ON_PRIMARY, color: LIME_ACCENT, borderColor: ON_PRIMARY }}
                          >
                            {t("redeem")}
                          </Button>
                          <Row gutter={24}>
                            <Col span={12}>
                              <Typography.Text
                                strong
                                style={{
                                  ...onLimeLabelStyle,
                                  display: "block",
                                  marginBottom: 4,
                                }}
                              >
                                {t("totalEarned")}
                              </Typography.Text>
                              <Typography.Title
                                level={2}
                                style={{
                                  margin: 0,
                                  color: ON_PRIMARY,
                                }}
                              >
                                <span aria-hidden="true">
                                  {animatedEarned.toLocaleString("id-ID")}
                                </span>
                                <span className="sr-only">
                                  {loyaltyStats.totalEarned.toLocaleString("id-ID")}
                                </span>
                              </Typography.Title>
                            </Col>
                            <Col span={12}>
                              <Typography.Text
                                strong
                                style={{
                                  ...onLimeLabelStyle,
                                  display: "block",
                                  marginBottom: 4,
                                }}
                              >
                                {t("totalRedeemed")}
                              </Typography.Text>
                              <Typography.Title
                                level={2}
                                style={{
                                  margin: 0,
                                  color: ON_PRIMARY,
                                }}
                              >
                                <span aria-hidden="true">
                                  {animatedRedeemed.toLocaleString("id-ID")}
                                </span>
                                <span className="sr-only">
                                  {loyaltyStats.totalRedeemed.toLocaleString("id-ID")}
                                </span>
                              </Typography.Title>
                            </Col>
                          </Row>
                          {loyaltyStats.pointsExpiring > 0 && (
                            <Card
                              size="small"
                              style={{
                                backgroundColor: "rgba(14, 15, 12, 0.06)",
                                borderColor: "rgba(14, 15, 12, 0.12)",
                              }}
                              styles={{ body: { padding: 16 } }}
                            >
                              <Space size={12} align="start">
                                <Calendar
                                  style={{
                                    width: 20,
                                    height: 20,
                                    color: ON_PRIMARY,
                                  }}
                                />
                                <Space orientation="vertical" size={0}>
                                  <Typography.Text
                                    strong
                                    style={{
                                      ...onLimeLabelStyle,
                                      display: "block",
                                    }}
                                  >
                                    {t("pointsExpiring")}
                                  </Typography.Text>
                                  <Typography.Text
                                    strong
                                    style={{
                                      color: ON_PRIMARY,
                                    }}
                                  >
                                    {t("pointsExpiringValue", {
                                      points:
                                        loyaltyStats.pointsExpiring.toLocaleString("id-ID"),
                                      date: loyaltyStats.expiryDate,
                                    })}
                                  </Typography.Text>
                                </Space>
                              </Space>
                            </Card>
                          )}
                        </Space>
                        <Trophy
                          style={{
                            position: "absolute",
                            bottom: -40,
                            right: -40,
                            width: 192,
                            height: 192,
                            opacity: 0.08,
                            transform: "rotate(-12deg)",
                            color: ON_PRIMARY,
                          }}
                        />
                      </Card>
                    </Col>

                    <Col xs={24} lg={10}>
                      <Card style={{ height: "100%" }}>
                        <Typography.Title
                          level={2}
                          style={{ marginTop: 0, marginBottom: 24 }}
                        >
                          {t("howToEarnPoints")}
                        </Typography.Title>
                        <Space
                          orientation="vertical"
                          size={24}
                          style={{ width: "100%" }}
                        >
                          {earnMethods.map(({ Icon, title, description }) => (
                            <Space key={title} size={16} align="start">
                              <div
                                style={iconBoxStyle(
                                  40,
                                  "var(--ant-color-primary-bg)",
                                )}
                              >
                                <Icon
                                  style={{
                                    width: 20,
                                    height: 20,
                                    color: "var(--ant-color-primary-text)",
                                  }}
                                />
                              </div>
                              <Space orientation="vertical" size={0}>
                                <Typography.Text strong>
                                  {title}
                                </Typography.Text>
                                <Typography.Text
                                  type="secondary"
                                  style={{ fontSize: 14 }}
                                >
                                  {description}
                                </Typography.Text>
                              </Space>
                            </Space>
                          ))}
                        </Space>
                      </Card>
                    </Col>
                  </Row>

                  <Space
                    orientation="vertical"
                    size={16}
                    style={{ width: "100%" }}
                  >
                    <Typography.Title level={2} style={{ margin: 0 }}>
                      {t("history")}
                    </Typography.Title>
                    <Card styles={{ body: { padding: 0 } }}>
                      {recentPoints.length === 0 ? (
                        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={t("historyEmpty")} />
                      ) : (
                      <div>
                        {recentPoints.map((point, index) => (
                          <div
                            key={`${point.date}-${index}`}
                            className="payu-participant-row"
                            style={{
                              padding: 24,
                              borderBottom: "1px solid var(--ant-color-border-secondary)",
                            }}
                          >
                            <Row
                              justify="space-between"
                              align="middle"
                              style={{ width: "100%" }}
                            >
                              <Space size={16}>
                                <div
                                  style={iconBoxStyle(
                                    48,
                                    point.type === "EARNED"
                                      ? "var(--ant-color-success-bg)"
                                      : "var(--ant-color-warning-bg)",
                                  )}
                                >
                                  {point.type === "EARNED" ? (
                                    <TrendingUp
                                      style={{
                                        width: 24,
                                        height: 24,
                                        color:
                                          "var(--ant-color-success-text)",
                                      }}
                                    />
                                  ) : (
                                    <History
                                      style={{
                                        width: 24,
                                        height: 24,
                                        color:
                                          "var(--ant-color-warning-text)",
                                      }}
                                    />
                                  )}
                                </div>
                                <Space orientation="vertical" size={0}>
                                  <Typography.Text strong>
                                    {point.description}
                                  </Typography.Text>
                                  <Typography.Text strong style={labelStyle}>
                                    {point.date}
                                  </Typography.Text>
                                </Space>
                              </Space>
                              <Typography.Text
                                strong
                                style={{
                                  fontSize: 18,
                                  color:
                                    point.type === "EARNED"
                                      ? "var(--ant-color-success-text)"
                                      : "var(--ant-color-warning-text)",
                                }}
                              >
                                {point.type === "EARNED" ? "+" : ""}
                                {point.points}
                              </Typography.Text>
                            </Row>
                          </div>
                        ))}
                      </div>
                      )}
                    </Card>
                  </Space>
                </Space>
              ),
            },
            {
              key: "cashback",
              label: t("cashback"),
              children: (
                <Space
                  orientation="vertical"
                  size={24}
                  style={{ width: "100%", viewTransitionName: "rewards-panel" }}
                >
                  <Row gutter={[24, 24]}>
                    <Col xs={24} lg={8}>
                      <Card
                        style={{
                          background:
                            "linear-gradient(135deg, var(--ant-color-text), var(--ant-color-text-secondary))",
                          border: "none",
                          height: "100%",
                        }}
                        styles={{ body: { padding: 24 } }}
                      >
                        <Space
                          orientation="vertical"
                          size={24}
                          style={{ width: "100%" }}
                        >
                          <Space size={12} align="start">
                            <div
                              style={iconBoxStyle(
                                56,
                                "rgba(232, 235, 230, 0.12)",
                              )}
                            >
                              <DollarSign
                                style={{
                                  width: 28,
                                  height: 28,
                                  color: SAGE_ON_INK,
                                }}
                              />
                            </div>
                            <Space orientation="vertical" size={0}>
                              <Typography.Text
                                strong
                                style={{ ...lightLabelStyle, display: "block" }}
                              >
                                {t("totalCashback")}
                              </Typography.Text>
                              <Typography.Title
                                level={2}
                                style={{
                                  margin: 0,
                                  color: SAGE_ON_INK,
                                  fontVariantNumeric: "tabular-nums",
                                }}
                              >
                                <span aria-hidden="true">
                                  {formatCurrency(animatedCashbackTotal)}
                                </span>
                                <span className="sr-only">
                                  {formatCurrency(cashbackTotal)}
                                </span>
                              </Typography.Title>
                            </Space>
                          </Space>
                          <Space
                            orientation="vertical"
                            size={0}
                            style={{ width: "100%" }}
                          >
                            <Row
                              justify="space-between"
                              align="middle"
                              style={{
                                padding: "12px 0",
                                borderBottom: "1px solid rgba(232, 235, 230, 0.14)",
                              }}
                            >
                              <Typography.Text
                                style={{
                                  fontSize: 14,
                                  color: `color-mix(in srgb, ${SAGE_ON_INK} 72%, ${INK_SURFACE})`,
                                }}
                              >
                                {t("credited")}
                              </Typography.Text>
                              <Typography.Text
                                strong
                                style={{
                                  color: SAGE_ON_INK,
                                  fontVariantNumeric: "tabular-nums",
                                }}
                              >
                                <span aria-hidden="true">
                                  {formatCurrency(animatedCashbackCredited)}
                                </span>
                                <span className="sr-only">
                                  {formatCurrency(cashbackCredited)}
                                </span>
                              </Typography.Text>
                            </Row>
                            <Row
                              justify="space-between"
                              align="middle"
                              style={{
                                padding: "12px 0",
                                borderBottom: "1px solid rgba(232, 235, 230, 0.14)",
                              }}
                            >
                              <Typography.Text
                                style={{
                                  fontSize: 14,
                                  color: `color-mix(in srgb, ${SAGE_ON_INK} 72%, ${INK_SURFACE})`,
                                }}
                              >
                                {t("pending")}
                              </Typography.Text>
                              <Typography.Text
                                strong
                                style={{
                                  color: SAGE_ON_INK,
                                  fontVariantNumeric: "tabular-nums",
                                }}
                              >
                                <span aria-hidden="true">
                                  {formatCurrency(animatedCashbackPending)}
                                </span>
                                <span className="sr-only">
                                  {formatCurrency(cashbackPending)}
                                </span>
                              </Typography.Text>
                            </Row>
                            <Row
                              justify="space-between"
                              align="middle"
                              style={{ paddingTop: 12 }}
                            >
                              <Typography.Text
                                style={{
                                  fontSize: 14,
                                  color: `color-mix(in srgb, ${SAGE_ON_INK} 72%, ${INK_SURFACE})`,
                                }}
                              >
                                {t("expired")}
                              </Typography.Text>
                              <Typography.Text
                                strong
                                style={{
                                  color: SAGE_ON_INK,
                                }}
                              >
                                {formatCurrency(asMoney("0"))}
                              </Typography.Text>
                            </Row>
                          </Space>
                        </Space>
                      </Card>
                    </Col>

                    <Col xs={24} lg={16}>
                      <Card style={{ height: "100%" }}>
                        <Typography.Title
                          level={2}
                          style={{ marginTop: 0, marginBottom: 24 }}
                        >
                          {t("activePromotions")}
                        </Typography.Title>
                        <Space
                          orientation="vertical"
                          size={16}
                          style={{ width: "100%" }}
                        >
                          {activePromotions.map((promo) => (
                            <Card key={promo.id} size="small">
                              <Row
                                justify="space-between"
                                align="middle"
                                gutter={[16, 16]}
                              >
                                <Space size={16}>
                                  <div
                                    style={iconBoxStyle(
                                      48,
                                      "var(--ant-color-primary-bg)",
                                    )}
                                  >
                                    <Gift
                                      style={{
                                        width: 24,
                                        height: 24,
                                        color:
                                          "var(--ant-color-primary-text)",
                                      }}
                                    />
                                  </div>
                                  <Space orientation="vertical" size={0}>
                                    <Typography.Text strong>
                                      {promo.name}
                                    </Typography.Text>
                                    <Typography.Text
                                      type="secondary"
                                      style={{ fontSize: 14 }}
                                    >
                                      {promo.description}
                                    </Typography.Text>
                                  </Space>
                                </Space>
                                <Space
                                  orientation="vertical"
                                  size={0}
                                  align="end"
                                >
                                  <Typography.Text
                                    strong
                                    style={{
                                      fontSize: 18,
                                      color: "var(--ant-color-primary-text)",
                                    }}
                                  >
                                    {promo.value}
                                  </Typography.Text>
                                  <Typography.Text
                                    strong
                                    style={{ ...labelStyle }}
                                  >
                                    {t("endsAt", { date: promo.endDate })}
                                  </Typography.Text>
                                </Space>
                              </Row>
                            </Card>
                          ))}
                        </Space>
                      </Card>
                    </Col>
                  </Row>

                  <Space
                    orientation="vertical"
                    size={16}
                    style={{ width: "100%" }}
                  >
                    <Typography.Title level={2} style={{ margin: 0 }}>
                      {t("cashbackHistory")}
                    </Typography.Title>
                    <Card styles={{ body: { padding: 0 } }}>
                      {cashbackHistory.length === 0 ? (
                        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={t("cashbackHistoryEmpty")} />
                      ) : (
                      <div>
                        {cashbackHistory.map((cb, index) => (
                          <div
                            key={`${cb.merchant}-${cb.date}-${index}`}
                            className="payu-participant-row"
                            style={{
                              padding: 24,
                              borderBottom: "1px solid var(--ant-color-border-secondary)",
                            }}
                          >
                            <Row
                              justify="space-between"
                              align="middle"
                              style={{ width: "100%" }}
                            >
                              <Space size={16}>
                                <div
                                  style={iconBoxStyle(
                                    48,
                                    cb.status === "credited"
                                      ? "var(--ant-color-success-bg)"
                                      : "var(--ant-color-warning-bg)",
                                  )}
                                >
                                  {cb.status === "credited" ? (
                                    <CheckCircle
                                      style={{
                                        width: 24,
                                        height: 24,
                                        color:
                                          "var(--ant-color-success-text)",
                                      }}
                                    />
                                  ) : (
                                    <Clock
                                      style={{
                                        width: 24,
                                        height: 24,
                                        color:
                                          "var(--ant-color-warning-text)",
                                      }}
                                    />
                                  )}
                                </div>
                                <Space orientation="vertical" size={4}>
                                  <Typography.Text strong>
                                    {cb.merchant}
                                  </Typography.Text>
                                  <Space size={8}>
                                    <Typography.Text
                                      type="secondary"
                                      style={{ fontSize: 14 }}
                                    >
                                      {cb.description}
                                    </Typography.Text>
                                    <Tag
                                      color={
                                        cb.status === "credited"
                                          ? "success"
                                          : "warning"
                                      }
                                    >
                                      {cb.status === "credited"
                                        ? t("credited")
                                        : t("pending")}
                                    </Tag>
                                  </Space>
                                  <Typography.Text
                                    strong
                                    style={{ ...labelStyle }}
                                  >
                                    {cb.date}
                                  </Typography.Text>
                                </Space>
                              </Space>
                              <Typography.Text strong style={{ fontSize: 18 }}>
                                {formatCurrency(cb.amount)}
                              </Typography.Text>
                            </Row>
                          </div>
                        ))}
                      </div>
                      )}
                    </Card>
                  </Space>
                </Space>
              ),
            },
            {
              key: "referral",
              label: (
                <Space size={8}>
                  <Share2 style={{ width: 16, height: 16 }} />
                  {t("referral")}
                </Space>
              ),
              children: (
                <Space
                  orientation="vertical"
                  size={24}
                  style={{ width: "100%", viewTransitionName: "rewards-panel" }}
                >
                  <Card
                    style={{
                      background: LIME_ACCENT,
                      border: "none",
                      position: "relative",
                      overflow: "hidden",
                    }}
                    styles={{ body: { padding: 24 } }}
                  >
                    <Space
                      orientation="vertical"
                      size={24}
                      style={{ width: "100%", position: "relative", zIndex: 1 }}
                    >
                      <Row justify="space-between" align="middle">
                        <Typography.Title
                          level={2}
                          style={{
                            margin: 0,
                            color: ON_PRIMARY,
                          }}
                        >
                          {t("yourReferralCode")}
                        </Typography.Title>
                        <div
                          style={iconBoxStyle(48, "rgba(14, 15, 12, 0.08)")}
                        >
                          <Gift
                            style={{
                              width: 24,
                              height: 24,
                              color: ON_PRIMARY,
                            }}
                          />
                        </div>
                      </Row>

                      <Card
                        size="small"
                        style={{
                          backgroundColor: "rgba(14, 15, 12, 0.06)",
                          borderColor: "rgba(14, 15, 12, 0.12)",
                        }}
                        styles={{ body: { padding: 24 } }}
                      >
                        <Row justify="space-between" align="middle">
                          <Typography.Title
                            level={2}
                            style={{
                              margin: 0,
                              letterSpacing: "0.15em",
                              color: ON_PRIMARY,
                            }}
                          >
                            {referralStats.code}
                          </Typography.Title>
                          <Button
                            shape="circle"
                            type="text"
                            disabled={!referralCode}
                            onClick={handleCopyReferralCode}
                            style={{
                              width: 48,
                              height: 48,
                              color: ON_PRIMARY,
                            }}
                            aria-label={copied ? t("codeCopiedInline") : t("copyCode")}
                            icon={
                              copied ? (
                                <CheckCircle
                                  className="animate-seal-lock"
                                  style={{ width: 24, height: 24 }}
                                />
                              ) : (
                                <Copy style={{ width: 24, height: 24 }} />
                              )
                            }
                          />
                        </Row>
                        <Typography.Text
                          aria-live="polite"
                          style={{
                            display: "block",
                            marginTop: 16,
                            fontSize: 14,
                            color: ON_PRIMARY,
                          }}
                        >
                          {copied
                            ? t("codeCopiedInline")
                            : t("shareCodeHint", {
                                points: referralStats.rewardPerReferral,
                              })}
                        </Typography.Text>
                      </Card>

                      <Row gutter={24}>
                        <Col span={12}>
                          <Typography.Text
                            strong
                            style={{
                              ...onLimeLabelStyle,
                              display: "block",
                              marginBottom: 4,
                            }}
                          >
                            {t("totalFriends")}
                          </Typography.Text>
                          <Typography.Title
                            level={2}
                            style={{
                              margin: 0,
                              color: ON_PRIMARY,
                            }}
                          >
                            {referralStats.totalReferrals}
                          </Typography.Title>
                        </Col>
                        <Col span={12}>
                          <Typography.Text
                            strong
                            style={{
                              ...onLimeLabelStyle,
                              display: "block",
                              marginBottom: 4,
                            }}
                          >
                            {t("joinedSuccessfully")}
                          </Typography.Text>
                          <Typography.Text
                            strong
                            style={{
                              fontSize: 24,
                              color: ON_PRIMARY,
                            }}
                          >
                            {referralStats.completedReferrals}
                          </Typography.Text>
                        </Col>
                      </Row>
                    </Space>
                    <Share2
                      style={{
                        position: "absolute",
                        bottom: -40,
                        right: -40,
                        width: 192,
                        height: 192,
                        opacity: 0.08,
                        transform: "rotate(-12deg)",
                        color: ON_PRIMARY,
                      }}
                    />
                  </Card>

                  <Card>
                    <Typography.Title
                      level={2}
                      style={{ marginTop: 0, marginBottom: 24 }}
                    >
                      {t("referralSummary")}
                    </Typography.Title>
                    <Space
                      orientation="vertical"
                      size={24}
                      style={{ width: "100%" }}
                    >
                      {referralSummaryRows.map(
                        ({ Icon, iconColor, iconBg, title, description }) => (
                          <Space key={title} size={16} align="start">
                            <div style={iconBoxStyle(40, iconBg)}>
                              <Icon
                                style={{
                                  width: 20,
                                  height: 20,
                                  color: iconColor,
                                }}
                              />
                            </div>
                            <Space orientation="vertical" size={0}>
                              <Typography.Text strong>{title}</Typography.Text>
                              <Typography.Text
                                type="secondary"
                                style={{ fontSize: 14 }}
                              >
                                {description}
                              </Typography.Text>
                            </Space>
                          </Space>
                        ),
                      )}
                    </Space>
                    <Button
                      type="primary"
                      size="large"
                      block
                      disabled={!referralCode}
                      onClick={handleShareReferral}
                      style={{ marginTop: 32, height: 56 }}
                    >
                      <Space size={8}>
                        {t("shareReferralLink")}
                        <ArrowRight style={{ width: 16, height: 16 }} />
                      </Space>
                    </Button>
                  </Card>
                </Space>
              ),
            },
          ]}
        />
      </Space>
    </DashboardLayout>
  );
}
