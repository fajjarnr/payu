"use client";

/* eslint-disable no-restricted-syntax -- display percentage uses Number for chart width, not Money arithmetic (ADR-0047 display only) */

import React from "react";
import { flushSync } from "react-dom";
import DashboardLayout from "@/components/DashboardLayout";
import { useAnimatedMoney, useAnimatedNumber, withViewTransition } from "@/lib/motion";
import {
  CreditCard,
  ShieldCheck,
  Wallet,
  ArrowRight,
  Percent,
  CheckCircle,
  Clock,
  Plus,
  FileText,
  TrendingUp,
  History,
} from "@/components/icons";
import {
  Button,
  Skeleton,
  Tabs,
  Card,
  Space,
  Flex,
  Row,
  Col,
  Divider,
  Typography,
  Tag,
  Progress,
  theme,
} from "antd";
import {
  useCreditScore,
  usePayLater,
  usePayLaterTransactions,
  useActivePreApprovals,
  useActivatePayLater,
  useApplyLoan,
  usePayLaterPayment,
} from "@/hooks";
import { useAuthStore } from "@/stores/authStore";
import { asMoney, compareCurrency, formatCurrency } from "@/lib/currency";
import { notify as toast } from "@/lib/notify";
import { useTranslations } from "next-intl";
import { useUIStore } from '@/stores';
import {
  BRAND_PANEL_FG,
  ON_PRIMARY,
  ON_BRAND,
  ON_LIME,
} from '@/theme/tokens';

export default function LendingPage() {
  const { token } = theme.useToken();
  const t = useTranslations("lending");
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const { user } = useAuthStore();
  const userId = user?.id ?? "";
  const { data: creditScoreData, isLoading: isLoadingScore } =
    useCreditScore(userId);
  const { data: payLaterData, isLoading: _isLoadingPayLater } =
    usePayLater(userId);
  const { data: payLaterTxns } = usePayLaterTransactions(userId);
  const { data: preApprovals, isLoading: isLoadingPreApprovals } =
    useActivePreApprovals(userId);
  const activatePayLater = useActivatePayLater();
  const applyLoan = useApplyLoan();
  const payLaterPayment = usePayLaterPayment();
  const [activeTab, setActiveTab] = React.useState("loans");
  const [appliedOfferId, setAppliedOfferId] = React.useState<string | null>(null);
  const switchTab = (key: string) => {
    withViewTransition(() => flushSync(() => setActiveTab(key)));
  };

  // ponytail: minimal wiring for L1-L7 — real mutations instead of toast-only stubs
  const handleActivatePayLater = async () => {
    try {
      await activatePayLater.mutateAsync({
        userId,
        request: {
          creditLimit: asMoney("5000000"),
        },
      });
      toast.success("PayLater berhasil diaktifkan");
    } catch (e: unknown) {
      toast.error(e instanceof Error ? e.message : "Gagal aktivasi PayLater");
    }
  };

  const handleApplyLoan = async (productName: string) => {
    try {
      // eslint-disable-next-line react-hooks/purity -- externalId generated per user action, not render
      const externalId = `ext-${Date.now()}`;
      await applyLoan.mutateAsync({
        userId,
        externalId,
        loanType: "PERSONAL_LOAN",
        principalAmount: asMoney("10000000"),
        tenureMonths: 12,
        purpose: productName,
      });
      setAppliedOfferId(productName);
      toast.success(`Pengajuan ${productName} telah diterima`);
    } catch (e: unknown) {
      toast.error(e instanceof Error ? e.message : "Gagal mengajukan pinjaman");
    }
  };

  const minimumPayment = payLaterData?.minimumPayment;
  const canPayBill = Boolean(
    minimumPayment && compareCurrency(minimumPayment, "0") > 0,
  );

  const handlePayBill = async () => {
    if (!minimumPayment || !canPayBill) return;
    try {
      await payLaterPayment.mutateAsync({ userId, amount: minimumPayment });
      toast.success("Pembayaran tagihan berhasil");
    } catch (e: unknown) {
      toast.error(e instanceof Error ? e.message : "Gagal membayar tagihan");
    }
  };

  // The API exposes approved offers, not marketing copy: show only real ones.
  const loanProducts = (preApprovals ?? []).filter(
    (offer) => offer.status === "APPROVED",
  );

  const formatPayLaterDate = (value?: string) => {
    if (!value) return "--";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return "--";
    return date.toLocaleDateString("id-ID", { day: "numeric", month: "short" });
  };

  const payLaterStats = {
    creditLimit: payLaterData?.creditLimit ?? "0",
    usedLimit: payLaterData?.usedLimit ?? "0",
    availableLimit: payLaterData?.availableLimit ?? "0",
    minimumPayment: payLaterData?.minimumPayment ?? "0",
    dueDate: payLaterData?.dueDate ?? "--",
    transactions: (payLaterTxns ?? []).map((t) => ({
      id: String(t.id),
      merchant: t.merchantName?.trim() || "Tidak diketahui",
      amount: t.amount,
      date: formatPayLaterDate(t.createdAt),
      status: t.type === "PAYMENT" ? "paid" : "pending",
    })),
  };

  const creditScore = {
    score: creditScoreData?.score ?? 0,
    grade: creditScoreData?.grade ?? "--",
    maxScore: 850,
    lastUpdated: creditScoreData?.lastUpdated ?? "--",
    factors: creditScoreData?.factors ?? [],
  };

  const creditUtilization =
    Number(payLaterStats.creditLimit) > 0
      ? (Number(payLaterStats.usedLimit) / Number(payLaterStats.creditLimit)) *
        100
      : 0;
  const animatedScore = Math.round(useAnimatedNumber(creditScore.score));
  const animatedCreditLimit = useAnimatedMoney(String(payLaterStats.creditLimit), {
    fromZero: true,
  });
  const animatedUsedLimit = useAnimatedMoney(String(payLaterStats.usedLimit), {
    fromZero: true,
  });
  const animatedAvailableLimit = useAnimatedMoney(
    String(payLaterStats.availableLimit),
    { fromZero: true },
  );
  const animatedMinimumPayment = useAnimatedMoney(
    String(payLaterStats.minimumPayment),
    { fromZero: true },
  );
  const animatedCreditUtilization = Math.round(
    useAnimatedNumber(creditUtilization),
  );
  const animatedOfferLimit = useAnimatedMoney(
    String(preApprovals?.[0]?.maxAmount ?? "0"),
    { fromZero: true },
  );

  return (
    <DashboardLayout>
      <Space orientation="vertical" size={24} style={{ width: "100%" }}>
        <Row justify="space-between" align="bottom" gutter={[16, 16]}>
          <div>
            <Typography.Title level={1} style={{ marginBottom: 0 }}>
              {t("title")}
            </Typography.Title>
            <Typography.Text type="secondary">
              {t("subtitle")}
            </Typography.Text>
          </div>
          <Button
            type="primary"
            size="large"
            onClick={handleActivatePayLater}
            disabled={activatePayLater.isPending}
            data-testid="activate-paylater-button"
          >
            <Plus style={{ width: 16, height: 16 }} />{" "}
            {activatePayLater.isPending ? t("processing") : t("activatePayLater")}
          </Button>
        </Row>
        <Tabs
          activeKey={activeTab}
          onChange={(key) => switchTab(String(key))}
          data-testid="lending-tabs"
          items={[
            {
              key: "loans",
              label: (
                <span data-testid="loans-tab">Pinjaman</span>
              ),
              children: (
                <Space
                  orientation="vertical"
                  size={16}
                  style={{ width: "100%", viewTransitionName: "lending-panel" }}
                >
                  <Row gutter={[16, 16]}>
                    <Col xs={24} lg={9}>
                      <Card
                        style={{
                          background: `linear-gradient(135deg, ${token.colorText}, ${token.colorTextSecondary})`,
                          color: token.colorBgContainer,
                          borderRadius: 24,
                        }}
                        styles={{ body: { padding: 24 } }}
                      >
                        <Row
                          justify="space-between"
                          align="top"
                          gutter={[16, 16]}
                        >
                          <div>
                            <Typography.Text
                              strong
                              style={{
                                fontSize: 12,
                                letterSpacing: "0.1em",
                                textTransform: "uppercase",
                                color: token.colorBgLayout,
                              }}
                            >
                              {t("creditScoreTitle")}
                            </Typography.Text>
                            <Space align="baseline" size={12} style={{ gap: 12 }}>
                              <Typography.Title
                                level={2}
                                style={{
                                  marginBottom: 0,
                                  color: token.colorBgContainer,
                                }}
                              >
                                {isLoadingScore ? (
                                  <Skeleton.Input
                                    active
                                    size="large"
                                    style={{ width: 80 }}
                                  />
                                ) : (
                                  <>
                                    <span aria-hidden="true">{animatedScore}</span>
                                    <span className="sr-only">{creditScore.score}</span>
                                  </>
                                )}
                              </Typography.Title>
                              <Tag color="success">
                                <Typography.Text
                                  strong
                                  style={{ color: token.colorPrimaryText }}
                                >
                                  Grade{" "}
                                  {isLoadingScore ? "..." : creditScore.grade}
                                </Typography.Text>
                              </Tag>
                            </Space>
                            <Typography.Text
                              strong
                              style={{
                                display: "block",
                                marginTop: 12,
                                fontSize: 12,
                                letterSpacing: "0.1em",
                                textTransform: "uppercase",
                                color: token.colorBgLayout,
                              }}
                            >
                              Terakhir diperbarui:{" "}
                              {isLoadingScore ? "..." : creditScore.lastUpdated}
                            </Typography.Text>
                          </div>
                          <div
                            style={{
                              width: 64,
                              height: 64,
                              borderRadius: 24,
                              display: "flex",
                              alignItems: "center",
                              justifyContent: "center",
                              background: "rgba(255,255,255,0.1)",
                            }}
                          >
                            <ShieldCheck
                              style={{
                                width: 32,
                                height: 32,
                                color: token.colorSuccessText,
                              }}
                            />
                          </div>
                        </Row>

                        <Space
                          orientation="vertical"
                          size={12}
                          style={{ marginTop: 32 }}
                        >
                          {isLoadingScore
                            ? [1, 2].map((i) => (
                                <Skeleton.Input
                                  key={i}
                                  active
                                  size="small"
                                  style={{ width: 192 }}
                                />
                              ))
                            : creditScore.factors.map((factor, i) => (
                                <Space key={i} size={12}>
                                  <div
                                    style={{
                                      width: 24,
                                      height: 24,
                                      borderRadius: "50%",
                                      display: "flex",
                                      alignItems: "center",
                                      justifyContent: "center",
                                      background: "rgba(255,255,255,0.2)",
                                    }}
                                  >
                                    <CheckCircle
                                      style={{
                                        width: 16,
                                        height: 16,
                                        color: token.colorSuccessText,
                                      }}
                                    />
                                  </div>
                                  <Typography.Text
                                    style={{ color: token.colorBgContainer }}
                                  >
                                    {factor}
                                  </Typography.Text>
                                </Space>
                              ))}
                        </Space>

                        <Progress
                          className="payu-goal-progress"
                          percent={
                            (creditScore.score / creditScore.maxScore) * 100
                          }
                          showInfo={false}
                          strokeColor={token.colorSuccess}
                          aria-label={t("creditScoreProgress")}
                          style={{ marginTop: 16 }}
                        />
                      </Card>
                    </Col>
                    <Col xs={24} lg={15}>
                      <Card style={{ height: "100%", borderRadius: 24 }}>
                        <div
                          style={{
                            width: 48,
                            height: 48,
                            borderRadius: 24,
                            display: "flex",
                            alignItems: "center",
                            justifyContent: "center",
                            marginBottom: 24,
                            background: token.colorPrimaryBg,
                          }}
                        >
                          <Wallet
                            style={{
                              width: 24,
                              height: 24,
                              color: token.colorPrimaryText,
                            }}
                          />
                        </div>
                        <Typography.Title
                          level={2}
                          style={{ marginBottom: 12 }}
                        >
                          {t("limitAvailable")}
                        </Typography.Title>
                        <Typography.Title
                          level={3}
                          style={{
                            marginBottom: 8,
                            color: token.colorPrimaryText,
                          }}
                        >
                          {isLoadingPreApprovals ? (
                            <Skeleton.Input
                              active
                              size="large"
                              style={{ width: 128 }}
                            />
                          ) : (
                            <>
                              <span aria-hidden="true">
                                {formatCurrency(animatedOfferLimit)}
                              </span>
                              <span className="sr-only">
                                {formatCurrency(preApprovals?.[0]?.maxAmount ?? "0")}
                              </span>
                            </>
                          )}
                        </Typography.Title>
                        <Typography.Text
                          strong
                          type="secondary"
                          style={{
                            fontSize: 12,
                            letterSpacing: "0.1em",
                            textTransform: "uppercase",
                          }}
                        >
                          Tersedia berdasarkan skor kredit
                        </Typography.Text>
                      </Card>
                    </Col>
                  </Row>

                  <Space
                    orientation="vertical"
                    size={16}
                    style={{ marginTop: 16, width: "100%" }}
                  >
                    <Typography.Title level={2} style={{ marginBottom: 0 }}>
                      {t("offersTitle")}
                    </Typography.Title>
                    <Typography.Text type="secondary">
                      {t("offersSubtitle")}
                    </Typography.Text>
                    <Row gutter={[16, 16]}>
                      {loanProducts.length === 0 ? (
                        <Col xs={24}>
                          <Card>
                            <Typography.Text type="secondary">
                              {t("offersEmpty")}
                            </Typography.Text>
                          </Card>
                        </Col>
                      ) : (
                        loanProducts.map((offer, i) => (
                          <Col xs={24} md={12} lg={8} key={offer.id}>
                            <Card
                              data-testid={`loan-product-${i}`}
                              style={{ height: "100%", borderRadius: 24 }}
                            >
                              <Flex justify="space-between" align="center">
                                <div
                                  style={{
                                    width: 40,
                                    height: 40,
                                    borderRadius: 12,
                                    display: "grid",
                                    placeItems: "center",
                                    background: token.colorPrimaryBg,
                                    color: token.colorPrimaryText,
                                  }}
                                >
                                  <FileText style={{ width: 20, height: 20 }} />
                                </div>
                                <Percent style={{ width: 20, height: 20 }} />
                              </Flex>
                              <Typography.Title level={3} style={{ marginTop: 16, marginBottom: 8 }}>
                                {formatCurrency(offer.maxAmount)}
                              </Typography.Title>
                              <Space orientation="vertical" size={8} style={{ width: "100%", marginBottom: 16 }}>
                                <Row justify="space-between" align="middle">
                                  <Typography.Text type="secondary">Bunga</Typography.Text>
                                  <Typography.Text strong style={{ color: token.colorPrimaryText }}>
                                    {offer.interestRate}
                                  </Typography.Text>
                                </Row>
                                <Row justify="space-between" align="middle">
                                  <Typography.Text type="secondary">Tenor</Typography.Text>
                                  <Typography.Text strong>{offer.maxTenureMonths} bulan</Typography.Text>
                                </Row>
                              </Space>
                              <Button
                                type="primary"
                                block
                                onClick={() => handleApplyLoan(offer.id)}
                                disabled={applyLoan.isPending || appliedOfferId === offer.id}
                                data-testid={`apply-loan-${i}`}
                              >
                                {appliedOfferId === offer.id ? (
                                  <>
                                    <CheckCircle
                                      className="animate-seal-lock"
                                      style={{ width: 16, height: 16, marginRight: 8 }}
                                    />
                                    {t("appliedLabel")}
                                  </>
                                ) : applyLoan.isPending ? (
                                  "Memproses..."
                                ) : (
                                  <>
                                    {t("applyNow")}
                                    <ArrowRight style={{ width: 16, height: 16 }} />
                                  </>
                                )}
                              </Button>
                            </Card>
                          </Col>
                        ))
                      )}
                    </Row>
                  </Space>
                </Space>
              ),
            },
            {
              key: "paylater",
              label: (
                <span data-testid="paylater-tab">PayLater</span>
              ),
              children: (
                <Space
                  orientation="vertical"
                  size={16}
                  style={{ width: "100%", viewTransitionName: "lending-panel" }}
                >
                  <Row gutter={[16, 16]}>
                    <Col xs={24} lg={16}>
                      <Card
                        style={{
                          background: `linear-gradient(135deg, ${token.colorPrimary}, ${token.colorPrimaryActive})`,
                          color: onPrimary, // ink label on the dark lime gradient, cream on the light emerald fill
                          borderRadius: 24,
                        }}
                        styles={{ body: { padding: 24 } }}
                      >
                        <Row
                          justify="space-between"
                          align="middle"
                          gutter={[16, 16]}
                          style={{ marginBottom: 24 }}
                        >
                          <div>
                            <Space
                              size={12}
                              align="center"
                              style={{ marginBottom: 12 }}
                            >
                              <div
                                style={{
                                  width: 48,
                                  height: 48,
                                  borderRadius: 24,
                                  display: "flex",
                                  alignItems: "center",
                                  justifyContent: "center",
                                  background: "rgba(6,40,31,0.12)",
                                }}
                              >
                                <CreditCard
                                  style={{ width: 24, height: 24 }}
                                />
                              </div>
                              <div>
                                <Typography.Text
                                  strong
                                  style={{
                                    display: "block",
                                    fontSize: 12,
                                    letterSpacing: "0.1em",
                                    textTransform: "uppercase",
                                    color: ON_PRIMARY,
                                  }}
                                >
                                  PayLater Limit
                                </Typography.Text>
                                <Typography.Title
                                  level={2}
                                  style={{
                                    marginBottom: 0,
                                    color: ON_PRIMARY,
                                  }}
                                >
                                  <span aria-hidden="true">
                                    {formatCurrency(animatedCreditLimit)}
                                  </span>
                                  <span className="sr-only">
                                    {formatCurrency(payLaterStats.creditLimit)}
                                  </span>
                                </Typography.Title>
                              </div>
                            </Space>
                            <Space
                              size={16}
                              style={{
                                fontSize: 12,
                                color: ON_PRIMARY,
                              }}
                            >
                              <Typography.Text
                                strong
                                style={{ color: ON_PRIMARY, fontVariantNumeric: "tabular-nums" }}
                              >
                                Terpakai:{" "}
                                <span aria-hidden="true">
                                  {formatCurrency(animatedUsedLimit)}
                                </span>
                                <span className="sr-only">
                                  {formatCurrency(payLaterStats.usedLimit)}
                                </span>
                              </Typography.Text>
                              <Typography.Text
                                strong
                                style={{ color: ON_PRIMARY }}
                              >
                                •
                              </Typography.Text>
                              <Typography.Text
                                strong
                                style={{ color: ON_PRIMARY, fontVariantNumeric: "tabular-nums" }}
                              >
                                Tersedia:{" "}
                                <span aria-hidden="true">
                                  {formatCurrency(animatedAvailableLimit)}
                                </span>
                                <span className="sr-only">
                                  {formatCurrency(payLaterStats.availableLimit)}
                                </span>
                              </Typography.Text>
                            </Space>
                          </div>

                          <div style={{ minWidth: 200 }}>
                            <Row justify="space-between" align="middle">
                              <Typography.Text
                                strong
                                style={{
                                  fontSize: 12,
                                  letterSpacing: "0.1em",
                                  textTransform: "uppercase",
                                  color: ON_PRIMARY,
                                }}
                              >
                                Penggunaan Limit
                              </Typography.Text>
                              <Typography.Text
                                strong
                                style={{ color: ON_PRIMARY, fontVariantNumeric: "tabular-nums" }}
                              >
                                <span aria-hidden="true">
                                  {animatedCreditUtilization}%
                                </span>
                                <span className="sr-only">
                                  {creditUtilization.toFixed(0)}%
                                </span>
                              </Typography.Text>
                            </Row>
                            <Progress
                              className="payu-goal-progress"
                              percent={creditUtilization}
                              showInfo={false}
                              strokeColor={ON_PRIMARY}
                              railColor="rgba(6,40,31,0.15)"
                              aria-label={t("limitUsageProgress")}
                              style={{ marginTop: 8 }}
                            />
                          </div>
                        </Row>

                        <Divider style={{ borderColor: "rgba(6,40,31,0.25)" }} />

                        <Row
                          justify="space-between"
                          align="middle"
                          gutter={[16, 16]}
                        >
                          <div>
                            <Typography.Text
                              strong
                              style={{
                                display: "block",
                                fontSize: 12,
                                letterSpacing: "0.1em",
                                textTransform: "uppercase",
                                color: ON_PRIMARY,
                              }}
                            >
                              Pembayaran Minimum
                            </Typography.Text>
                            <Typography.Title
                              level={3}
                              style={{
                                marginBottom: 0,
                                color: ON_PRIMARY,
                              }}
                            >
                              <span aria-hidden="true">
                                {formatCurrency(animatedMinimumPayment)}
                              </span>
                              <span className="sr-only">
                                {formatCurrency(payLaterStats.minimumPayment)}
                              </span>
                            </Typography.Title>
                          </div>
                          <Button
                            size="large"
                            onClick={handlePayBill}
                            disabled={payLaterPayment.isPending || !canPayBill}
                            data-testid="pay-bill-button"
                            style={{
                              background: ON_PRIMARY,
                              color: BRAND_PANEL_FG,
                            }}
                          >
                            {payLaterPayment.isPending
                              ? "Memproses..."
                              : "Bayar Tagihan"}
                          </Button>
                        </Row>
                      </Card>
                    </Col>
                    <Col xs={24} lg={8}>
                      <Card style={{ height: "100%", borderRadius: 24 }}>
                        <Row
                          justify="space-between"
                          align="top"
                          style={{ marginBottom: 24 }}
                        >
                          <Typography.Title
                            level={2}
                            style={{ marginBottom: 0 }}
                          >
                            Ringkasan Transaksi
                          </Typography.Title>
                          <div
                            style={{
                              width: 32,
                              height: 32,
                              borderRadius: 12,
                              display: "flex",
                              alignItems: "center",
                              justifyContent: "center",
                              background: token.colorPrimaryBg,
                            }}
                          >
                            <TrendingUp
                              style={{
                                width: 16,
                                height: 16,
                                color: token.colorPrimaryText,
                              }}
                            />
                          </div>
                        </Row>
                        <Space
                          orientation="vertical"
                          size={16}
                          style={{ width: "100%" }}
                        >
                          <Row
                            justify="space-between"
                            align="middle"
                            style={{
                              paddingTop: 12,
                              paddingBottom: 12,
                              borderBottom: `1px solid ${token.colorBorderSecondary}`,
                            }}
                          >
                            <Typography.Text type="secondary">
                              Total Transaksi
                            </Typography.Text>
                            <Typography.Text strong style={{ fontSize: 16 }}>
                              {payLaterStats.transactions.length}
                            </Typography.Text>
                          </Row>
                          <Row
                            justify="space-between"
                            align="middle"
                            style={{
                              paddingTop: 12,
                              paddingBottom: 12,
                              borderBottom: `1px solid ${token.colorBorderSecondary}`,
                            }}
                          >
                            <Typography.Text type="secondary">
                              Pembayaran Berhasil
                            </Typography.Text>
                            <Typography.Text
                              strong
                              style={{
                                fontSize: 16,
                                color: token.colorPrimaryText,
                              }}
                            >
                              {
                                payLaterStats.transactions.filter(
                                  (t) => t.status === "paid",
                                ).length
                              }
                            </Typography.Text>
                          </Row>
                          <Row
                            justify="space-between"
                            align="middle"
                            style={{ paddingTop: 12, paddingBottom: 12 }}
                          >
                            <Typography.Text type="secondary">
                              Menunggu Pembayaran
                            </Typography.Text>
                            <Typography.Text
                              strong
                              style={{
                                fontSize: 16,
                                color: token.colorWarning,
                              }}
                            >
                              {
                                payLaterStats.transactions.filter(
                                  (t) => t.status !== "paid",
                                ).length
                              }
                            </Typography.Text>
                          </Row>
                        </Space>
                      </Card>
                    </Col>
                  </Row>
                  <Space
                    orientation="vertical"
                    size={16}
                    style={{ marginTop: 16, width: "100%" }}
                  >
                    <Typography.Title level={2} style={{ marginBottom: 0 }}>
                      {t("historyTitle")}
                    </Typography.Title>
                    <Card styles={{ body: { padding: 0 } }} style={{ borderRadius: 24, overflow: "hidden" }}>
                      {payLaterStats.transactions.length === 0 ? (
                        <Flex
                          vertical
                          align="center"
                          justify="center"
                          style={{ padding: "32px 24px", textAlign: "center" }}
                        >
                          <History style={{ fontSize: 48, opacity: 0.2 }} />
                          <Typography.Text strong type="secondary">
                            {t("historyEmpty")}
                          </Typography.Text>
                        </Flex>
                      ) : (
                      <div>
                        {payLaterStats.transactions.map((txn) => (
                          <div
                            key={txn.id}
                            data-testid={`transaction-${txn.id}`}
                            className="payu-participant-row"
                            style={{
                              padding: "16px 24px",
                              borderBottom: "1px solid var(--ant-color-border-secondary)",
                            }}
                          >
                            <Row
                              justify="space-between"
                              align="middle"
                              style={{ width: "100%" }}
                              gutter={[16, 16]}
                            >
                              <Space size={16}>
                                <div
                                  style={{
                                    width: 48,
                                    height: 48,
                                    borderRadius: 24,
                                    display: "flex",
                                    alignItems: "center",
                                    justifyContent: "center",
                                    background:
                                      txn.status === "paid"
                                        ? token.colorSuccessBg
                                        : token.colorWarningBg,
                                    color:
                                      txn.status === "paid"
                                        ? token.colorSuccessText
                                        : token.colorWarning,
                                  }}
                                >
                                  {txn.status === "paid" ? (
                                    <CheckCircle
                                      style={{ width: 24, height: 24 }}
                                    />
                                  ) : (
                                    <Clock style={{ width: 24, height: 24 }} />
                                  )}
                                </div>
                                <div>
                                  <Typography.Text strong>
                                    {txn.merchant}
                                  </Typography.Text>
                                  <Typography.Text
                                    strong
                                    type="secondary"
                                    style={{
                                      display: "block",
                                      fontSize: 12,
                                      letterSpacing: "0.1em",
                                    }}
                                  >
                                    {txn.date}
                                  </Typography.Text>
                                </div>
                              </Space>
                              <div style={{ textAlign: "right" }}>
                                <Typography.Text
                                  strong
                                  style={{ display: "block", fontSize: 16 }}
                                >
                                  {formatCurrency(txn.amount)}
                                </Typography.Text>
                                <Typography.Text
                                  strong
                                  style={{
                                    fontSize: 12,
                                    letterSpacing: "0.1em",
                                    color:
                                      txn.status === "paid"
                                        ? token.colorPrimaryText
                                        : token.colorWarning,
                                  }}
                                >
                                  {txn.status === "paid"
                                    ? "Dibayar"
                                    : "Menunggu Pembayaran"}
                                </Typography.Text>
                              </div>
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
          ]}
        />
      </Space>
    </DashboardLayout>
  );
}
