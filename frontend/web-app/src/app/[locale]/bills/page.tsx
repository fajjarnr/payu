"use client";

import {
  Smartphone,
  Zap,
  Droplets,
  Wifi,
  CreditCard,
  Heart,
  Tv,
  Gamepad2,
  ChevronRight,
  CheckCircle2,
  Plus,
  Search,
} from "@/components/icons";
import { useMutation, useQuery } from "@tanstack/react-query";
import { CreatePaymentRequest, PaymentResponse } from "@/types";
import api from "@/lib/api";
import { useState } from "react";
import { flushSync } from "react-dom";
import { useTranslations } from "next-intl";
import { useAnimatedMoney, withViewTransition } from "@/lib/motion";
import { useRouter } from "next/navigation";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import { Link } from "@/lib/navigation";
import {
  Button,
  Card,
  Col,
  Divider,
  Empty,
  Flex,
  Grid,
  Input,
  Row,
  Space,
  Table,
  Tag,
  theme,
  type TableColumnsType,
  Typography,
} from "antd";
import { useAuthStore } from "@/stores/authStore";
import { idempotencyKeyFor } from "@/lib/utils";
import { notify as toast } from "@/lib/notify";
import { addCurrency, asMoney, compareCurrency, divideCurrency, formatCurrency, parseCurrencyExact } from "@/lib/currency";
import { ON_PRIMARY } from "@/theme/tokens";

type BillerIcon = React.ComponentType<{ style?: React.CSSProperties }>;

interface Biller {
  name: string;
  icon: BillerIcon;
  /** Tile background / icon colour from the antd theme (dark-mode aware). */
  bg: string;
  fg: string;
  code: string;
}

interface PaymentSuccess {
  billerName: string;
  billerCode: string;
  billerIcon: BillerIcon;
  billerBg: string;
  billerFg: string;
  customerId: string;
  amount: string;
  timestamp: Date;
}

export default function BillsPage() {
  const t = useTranslations("bills");
  const router = useRouter();
  const { accountId: authAccountId } = useAuthStore();
  const { token } = theme.useToken();
  const screens = Grid.useBreakpoint();
  const isSm = Boolean(screens.sm);
  const [selectedBiller, setSelectedBiller] = useState<Biller | null>(null);
  const [customerId, setCustomerId] = useState("");
  const [amount, setAmount] = useState("");
  const [showSuccess, setShowSuccess] = useState(false);
  const [successData, setSuccessData] = useState<PaymentSuccess | null>(null);
  const [billerQuery, setBillerQuery] = useState("");

  const billers: Biller[] = [
    {
      name: t("billerTypes.pulsa"),
      icon: Smartphone,
      bg: token.colorPrimaryBg,
      fg: token.colorPrimaryText,
      code: "PULSA",
    },
    {
      name: t("billerTypes.pln"),
      icon: Zap,
      bg: token.colorWarningBg,
      fg: token.colorWarningText,
      code: "PLN",
    },
    {
      name: t("billerTypes.pdam"),
      icon: Droplets,
      bg: token.colorPrimaryBg,
      fg: token.colorPrimaryTextActive,
      code: "PDAM",
    },
    {
      name: t("billerTypes.internet"),
      icon: Wifi,
      bg: token.colorPrimaryBg,
      fg: token.colorPrimaryTextHover,
      code: "INTERNET",
    },
    {
      name: t("billerTypes.cards"),
      icon: CreditCard,
      bg: token.colorWarningBg,
      fg: token.colorWarningText,
      code: "CARDS",
    },
    {
      name: t("billerTypes.bpjs"),
      icon: Heart,
      bg: token.colorSuccess,
      // Lime fill: the icon needs the dark ink (white is unreadable on lime).
      fg: ON_PRIMARY,
      code: "BPJS",
    },
    {
      name: t("billerTypes.tv"),
      icon: Tv,
      bg: token.colorErrorBg,
      fg: token.colorErrorText,
      code: "TV",
    },
    {
      name: t("billerTypes.voucher"),
      icon: Gamepad2,
      bg: token.colorPrimaryBg,
      fg: token.colorPrimaryTextActive,
      code: "VOUCHER",
    },
  ];

  const accountId = authAccountId;

  const { data: recentPayments, isLoading } = useQuery({
    queryKey: ["recent-payments", accountId],
    queryFn: async () => {
      const response = await api.get("/payments?size=5");
      return response.data;
    },
    enabled: !!accountId,
  });

  const paymentMutation = useMutation({
    mutationFn: (data: CreatePaymentRequest) => {
      // FE-IDM-003: deterministic idempotency key so a safe retry of the same
      // bill payment reuses the same key (no duplicate mutation on timeout/retry).
      return api.post("/payments", data, {
        headers: {
          "X-Idempotency-Key": idempotencyKeyFor(
            "billing:pay",
            `${data.billerCode}:${data.customerId}:${data.amount}`,
          ),
        },
      });
    },
    onSuccess: () => {
      toast.info(
        t("paymentSuccessToast", {
          biller: selectedBiller?.name ?? "",
          amount: formatCurrency(amount),
        }),
        "success",
      );
      withViewTransition(() =>
        flushSync(() => {
          setSuccessData({
            billerName: selectedBiller?.name ?? "",
            billerCode: selectedBiller?.code ?? "",
            billerIcon: selectedBiller?.icon ?? Zap,
            billerBg: selectedBiller?.bg ?? token.colorPrimaryBg,
            billerFg: selectedBiller?.fg ?? token.colorPrimaryText,
            customerId,
            amount,
            timestamp: new Date(),
          });
          setShowSuccess(true);
          setSelectedBiller(null);
          setCustomerId("");
          setAmount("");
        }),
      );
    },
    onError: (error) => {
      console.error("Pembayaran gagal:", error);
      toast.error(t("paymentErrorToast"));
    },
  });

  const handlePay = () => {
    if (
      !selectedBiller ||
      !customerId ||
      !amount ||
      compareCurrency(amount, "0") <= 0
    ) {
      toast.warning(t("fillAllFields"));
      return;
    }

    const data: CreatePaymentRequest = {
      accountId: authAccountId ?? "",
      billerCode: selectedBiller.code,
      customerId,
      amount: parseCurrencyExact(amount),
    };

    paymentMutation.mutate(data);
  };

  const recentBills: PaymentResponse[] = recentPayments?.content || [];
  const billingTotal = recentBills.reduce(
    (sum, bill: PaymentResponse) => addCurrency(sum, bill.amount),
    asMoney("0"),
  );
  const billingAverage = recentBills.length
    ? divideCurrency(billingTotal, recentBills.length)
    : asMoney("0");
  const animatedBillingTotal = useAnimatedMoney(String(billingTotal), {
    fromZero: true,
  });
  const animatedBillingAverage = useAnimatedMoney(String(billingAverage), {
    fromZero: true,
  });
  const filteredBillers = billers.filter((item) =>
    item.name.toLowerCase().includes(billerQuery.trim().toLowerCase()),
  );

  const historyColumns: TableColumnsType<PaymentResponse> = [
    {
      title: t("tableBiller"),
      dataIndex: "billerCode",
      key: "billerCode",
      render: (code: string, bill: PaymentResponse) => (
        <div>
          <Typography.Text
            strong
            style={{
              display: "block",
              fontSize: 13,
              letterSpacing: "0.05em",
              textTransform: "uppercase",
            }}
          >
            {code}
          </Typography.Text>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            {bill.customerId}
          </Typography.Text>
        </div>
      ),
    },
    {
      title: t("tablePeriod"),
      dataIndex: "createdAt",
      key: "createdAt",
      render: (value: string) => (
        <Typography.Text type="secondary">
          {new Date(value).toLocaleDateString("id-ID", {
            month: "short",
            year: "numeric",
          })}
        </Typography.Text>
      ),
    },
    {
      title: t("tableReference"),
      dataIndex: "referenceNumber",
      key: "referenceNumber",
      render: (value: string) => (
        <Typography.Text code>{value}</Typography.Text>
      ),
    },
    {
      title: t("tableStatus"),
      dataIndex: "status",
      key: "status",
      render: (status: string) => <Tag color="success">{status}</Tag>,
    },
    {
      title: t("tableAmount"),
      dataIndex: "amount",
      key: "amount",
      align: "right" as const,
      render: (value: string) => (
        <Typography.Text strong style={{ fontVariantNumeric: "tabular-nums" }}>
          {formatCurrency(value)}
        </Typography.Text>
      ),
    },
  ];

  if (showSuccess && successData) {
    const SuccessIcon = successData.billerIcon;
    return (
      <DashboardLayout>
        <div className="overflow-x-hidden">
          <Flex
            vertical
            align="center"
            justify="center"
            style={{
              minHeight: "60vh",
              padding: "48px 16px",
              textAlign: "center",
            }}
          >
            <Flex vertical align="center" className="animate-fade-in">
              <Flex
                align="center"
                justify="center"
                className="animate-seal-lock"
                style={{
                  width: 80,
                  height: 80,
                  marginBottom: 32,
                  borderRadius: "50%",
                  background: token.colorPrimaryBg,
                  // Deep positive-green: the lime on its own tint is unreadable.
                  color: token.colorPrimaryText,
                }}
              >
                <CheckCircle2 style={{ fontSize: 40 }} />
              </Flex>

              <Typography.Title level={1} style={{ marginBottom: 8 }}>
                {t("successTitle")}
              </Typography.Title>
              <Typography.Text
                type="secondary"
                strong
                style={{ display: "block", marginBottom: 40, fontSize: 14 }}
              >
                {t("successSubtitle")}
              </Typography.Text>

              <Card
                className="animate-receipt-unfold"
                style={{
                  width: "100%",
                  maxWidth: 448,
                  marginBottom: 40,
                  viewTransitionName: "bill-surface",
                }}
              >
                <Flex align="center" gap={16}>
                  <Flex
                    align="center"
                    justify="center"
                    style={{
                      width: 48,
                      height: 48,
                      borderRadius: 12,
                      background: successData.billerBg,
                      color: successData.billerFg,
                      viewTransitionName: `bill-biller-${successData.billerCode}`,
                    }}
                  >
                    <SuccessIcon style={{ fontSize: 24 }} />
                  </Flex>
                  <div style={{ textAlign: "left" }}>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{
                        display: "block",
                        marginBottom: 4,
                        fontSize: 12,
                        letterSpacing: "0.1em",
                        textTransform: "uppercase",
                      }}
                    >
                      {t("serviceProvider")}
                    </Typography.Text>
                    <Typography.Title level={2} style={{ margin: 0 }}>
                      {successData.billerName}
                    </Typography.Title>
                  </div>
                </Flex>

                <Divider />

                <Space orientation="vertical" size={16} style={{ width: "100%" }}>
                  <Flex justify="space-between" align="center" gap={16}>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{
                        fontSize: 12,
                        letterSpacing: "0.1em",
                        textTransform: "uppercase",
                      }}
                    >
                      {t("customerId")}
                    </Typography.Text>
                    <Typography.Text strong style={{ fontSize: 14 }}>
                      {successData.customerId}
                    </Typography.Text>
                  </Flex>
                  <Flex justify="space-between" align="center" gap={16}>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{
                        fontSize: 12,
                        letterSpacing: "0.1em",
                        textTransform: "uppercase",
                      }}
                    >
                      {t("amount")}
                    </Typography.Text>
                    <Typography.Title
                      level={3}
                      className="animate-amount-settle"
                      style={{ margin: 0, fontVariantNumeric: "tabular-nums" }}
                    >
                      {formatCurrency(successData.amount)}
                    </Typography.Title>
                  </Flex>
                  <Flex justify="space-between" align="center" gap={16}>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{
                        fontSize: 12,
                        letterSpacing: "0.1em",
                        textTransform: "uppercase",
                      }}
                    >
                      {t("timeLabel")}
                    </Typography.Text>
                    <Typography.Text strong style={{ fontSize: 14 }}>
                      {successData.timestamp.toLocaleString("id-ID", {
                        day: "numeric",
                        month: "long",
                        year: "numeric",
                        hour: "2-digit",
                        minute: "2-digit",
                      })}
                    </Typography.Text>
                  </Flex>
                </Space>
              </Card>

              <Flex
                vertical={!isSm}
                gap={16}
                style={{ width: "100%", maxWidth: 448 }}
              >
                <Button
                  type="primary"
                  onClick={() =>
                    withViewTransition(() =>
                      flushSync(() => {
                        setShowSuccess(false);
                        setSuccessData(null);
                      }),
                    )
                  }
                  style={{ flex: isSm ? 1 : undefined, height: 56 }}
                >
                  {t("payAgain")}
                </Button>
                <Button
                  type="default"
                  onClick={() => router.push("/dashboard")}
                  style={{ flex: isSm ? 1 : undefined, height: 56 }}
                >
                  {t("backToDashboard")}
                </Button>
              </Flex>
            </Flex>
          </Flex>
        </div>
      </DashboardLayout>
    );
  }

  if (selectedBiller) {
    return (
      <DashboardLayout>
        <div className="overflow-x-hidden">
          <Space orientation="vertical" size={24} style={{ width: "100%" }}>
            <Button
              type="default"
              onClick={() =>
                withViewTransition(() => flushSync(() => setSelectedBiller(null)))
              }
              aria-label={t("back")}
              icon={
                <ChevronRight
                  style={{ fontSize: 24, transform: "rotate(180deg)" }}
                />
              }
              style={{ width: 48, height: 48 }}
            />

            <Card style={{ position: "relative", overflow: "hidden", viewTransitionName: "bill-surface" }}>
              <div
                aria-hidden="true"
                style={{
                  position: "absolute",
                  top: 0,
                  right: 0,
                  width: 256,
                  maxWidth: "100%",
                  height: 256,
                  borderRadius: "50%",
                  background: selectedBiller.bg,
                  opacity: 0.1,
                  filter: "blur(48px)",
                  zIndex: 0,
                }}
              />

              <Flex
                align="center"
                gap={24}
                style={{ position: "relative", zIndex: 1 }}
              >
                <Flex
                  align="center"
                  justify="center"
                  style={{
                    width: 80,
                    height: 80,
                    borderRadius: 24,
                    background: selectedBiller.bg,
                    color: selectedBiller.fg,
                    viewTransitionName: `bill-biller-${selectedBiller.code}`,
                  }}
                >
                  <selectedBiller.icon style={{ fontSize: 36 }} />
                </Flex>
                <div>
                  <Typography.Text
                    strong
                    style={{
                      display: "block",
                      marginBottom: 4,
                      fontSize: 12,
                      letterSpacing: "0.1em",
                      color: token.colorTextDescription,
                    }}
                  >
                    {t("serviceProvider")}
                  </Typography.Text>
                  <Typography.Title level={2} style={{ margin: 0 }}>
                    {selectedBiller.name}
                  </Typography.Title>
                  <Typography.Text
                    strong
                    style={{
                      fontSize: 12,
                      letterSpacing: "0.1em",
                      color: token.colorSuccessText,
                    }}
                  >
                    {t("officialPartner")}
                  </Typography.Text>
                </div>
              </Flex>

              <Divider />

              <Space
                orientation="vertical"
                size={24}
                style={{ width: "100%", position: "relative", zIndex: 1 }}
              >
                <Flex vertical gap={8} style={{ width: "100%" }}>
                  <label
                    htmlFor="bills-customer-id"
                    style={{
                      fontSize: 12,
                      fontWeight: 600,
                      letterSpacing: "0.1em",
                      textTransform: "uppercase",
                      color: token.colorTextSecondary,
                    }}
                  >
                    {t("customerIdOrAccount")}
                  </label>
                  <Input
                    id="bills-customer-id"
                    type="text"
                    value={customerId}
                    onChange={(e) => setCustomerId(e.target.value)}
                    placeholder={t("enterCustomerIdPlaceholder")}
                    style={{ height: 64, fontSize: 20 }}
                  />
                </Flex>

                <Flex vertical gap={8} style={{ width: "100%" }}>
                  <label
                    htmlFor="bills-amount"
                    style={{
                      fontSize: 12,
                      fontWeight: 600,
                      letterSpacing: "0.1em",
                      textTransform: "uppercase",
                      color: token.colorTextSecondary,
                    }}
                  >
                    {t("paymentAmountLabel")}
                  </label>
                  <Input
                    id="bills-amount"
                    type="text"
                    inputMode="decimal"
                    value={amount}
                    onChange={(e) => setAmount(e.target.value)}
                    placeholder="0"
                    prefix={
                      <span
                        style={{
                          fontSize: 24,
                          fontWeight: 600,
                          color: token.colorTextDescription,
                        }}
                      >
                        Rp
                      </span>
                    }
                    style={{ height: 80, fontSize: 32 }}
                  />
                </Flex>
              </Space>
            </Card>

            <Flex vertical gap={24}>
              <Button
                type="primary"
                block
                size="large"
                onClick={handlePay}
                disabled={paymentMutation.isPending}
              >
                {paymentMutation.isPending
                  ? t("processingShort")
                  : t("confirmAndPay")}
              </Button>
              <Typography.Text
                type="secondary"
                strong
                style={{
                  display: "block",
                  textAlign: "center",
                  fontSize: 12,
                  letterSpacing: "0.1em",
                  textTransform: "uppercase",
                  color: token.colorTextDescription,
                }}
              >
                {t("encryptedTransactionNote")}
              </Typography.Text>
            </Flex>
          </Space>
        </div>
      </DashboardLayout>
    );
  }

  return (
    <DashboardLayout>
      <div className="overflow-x-hidden">
        <Space orientation="vertical" size={24} style={{ width: "100%" }}>
          <PageHeader
            title={t("title")}
            subtitle={t("subtitle")}
            actions={
              <Button type="primary" size="small"
                onClick={() =>
                  document
                    .getElementById("bills-categories")
                    ?.scrollIntoView({ behavior: "smooth", block: "start" })
                }
              >
                <Plus style={{ marginRight: 8 }} /> {t("newBill")}
              </Button>
            }
          />

        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12} md={8}>
            <Card styles={{ body: { padding: 20, height: "100%" } }}>
              <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12 }}>
                <Typography.Text type="secondary" style={{ fontSize: 13, fontWeight: 500 }}>
                  {t("statTotal")}
                </Typography.Text>
                <div aria-hidden="true" style={{ width: 40, height: 40, flex: "none", borderRadius: 12, display: "flex", alignItems: "center", justifyContent: "center", backgroundColor: token.colorPrimaryBg, color: token.colorPrimaryText }}>
                  <Zap style={{ width: 20, height: 20 }} />
                </div>
              </div>
              <Typography.Title level={2} style={{ margin: "12px 0 0", fontVariantNumeric: "tabular-nums", letterSpacing: "-0.02em" }}>
                <span aria-hidden="true">{formatCurrency(animatedBillingTotal)}</span>
                <span className="sr-only">{formatCurrency(billingTotal)}</span>
              </Typography.Title>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {t("statRecentPaymentsFoot", { count: recentBills.length })}
              </Typography.Text>
            </Card>
          </Col>
          <Col xs={24} sm={12} md={8}>
            <Card styles={{ body: { padding: 20, height: "100%" } }}>
              <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12 }}>
                <Typography.Text type="secondary" style={{ fontSize: 13, fontWeight: 500 }}>
                  {t("statPaymentCount")}
                </Typography.Text>
                <div aria-hidden="true" style={{ width: 40, height: 40, flex: "none", borderRadius: 12, display: "flex", alignItems: "center", justifyContent: "center", backgroundColor: token.colorSuccessBg, color: token.colorSuccessText }}>
                  <CheckCircle2 style={{ width: 20, height: 20 }} />
                </div>
              </div>
              <Typography.Title level={2} style={{ margin: "12px 0 0", fontVariantNumeric: "tabular-nums" }}>
                {recentBills.length}
              </Typography.Title>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {t("statPaymentCountFoot")}
              </Typography.Text>
            </Card>
          </Col>
          <Col xs={24} sm={12} md={8}>
            <Card styles={{ body: { padding: 20, height: "100%" } }}>
              <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12 }}>
                <Typography.Text type="secondary" style={{ fontSize: 13, fontWeight: 500 }}>
                  {t("statAverage")}
                </Typography.Text>
                <div aria-hidden="true" style={{ width: 40, height: 40, flex: "none", borderRadius: 12, display: "flex", alignItems: "center", justifyContent: "center", backgroundColor: token.colorFillTertiary, color: token.colorTextSecondary }}>
                  <CreditCard style={{ width: 20, height: 20 }} />
                </div>
              </div>
              <Typography.Title level={2} style={{ margin: "12px 0 0", fontVariantNumeric: "tabular-nums", letterSpacing: "-0.02em" }}>
                <span aria-hidden="true">{formatCurrency(animatedBillingAverage)}</span>
                <span className="sr-only">{formatCurrency(billingAverage)}</span>
              </Typography.Title>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {t("statAverageFoot")}
              </Typography.Text>
            </Card>
          </Col>
        </Row>
          <Row gutter={[16, 16]} align="stretch">
            <Col xs={24} lg={16}>
              <Card
                style={{ height: "100%" }}
                title={
                  <Typography.Title level={2} style={{ margin: 0, fontSize: 18 }}>
                    {t("historyTitle")}
                  </Typography.Title>
                }
                extra={
                  <Link
                    href="/transactions"
                    className="payu-focus-ring"
                    style={{ display: "inline-flex", alignItems: "center", minHeight: 44, fontSize: 13, fontWeight: 600 }}
                  >
                    {t("viewAll")}
                  </Link>
                }
              >
                {!isLoading && recentBills.length > 0 ? (
                  <Table<PaymentResponse>
                    rowKey="id"
                    dataSource={recentBills}
                    columns={historyColumns}
                    pagination={false}
                    size="middle"
                    scroll={{ x: 640 }}
                  />
                ) : (
                  <Flex
                    vertical
                    align="center"
                    justify="center"
                    gap={16}
                    style={{ padding: 32 }}
                  >
                    <Empty
                      image={Empty.PRESENTED_IMAGE_SIMPLE}
                      description={
                        <Typography.Text type="secondary">
                          {t("noRecentPayments")}
                        </Typography.Text>
                      }
                    />
                  </Flex>
                )}
              </Card>
            </Col>
            <Col xs={24} lg={8}>
              <Card
                id="bills-categories"
                style={{ height: "100%" }}
                title={
                  <Typography.Title level={2} style={{ margin: 0, fontSize: 18 }}>
                    {t("categoryTitle")}
                  </Typography.Title>
                }
              >
                <Input
                  aria-label={t("searchAria")}
                  placeholder={t("searchPlaceholder")}
                  value={billerQuery}
                  onChange={(event) => setBillerQuery(event.target.value)}
                  allowClear
                  prefix={<Search style={{ fontSize: 16, color: token.colorTextSecondary }} />}
                  style={{ marginBottom: 12 }}
                />
                {filteredBillers.length === 0 ? (
                  <Typography.Text type="secondary" style={{ display: "block", padding: "12px 0" }}>
                    {t("noBillers")}
                  </Typography.Text>
                ) : null}
                <Row gutter={[12, 12]}>
                  {filteredBillers.map((item) => (
                    <Col key={item.name} xs={12}>
                      <Button
                        type="text"
                        onClick={() =>
                          withViewTransition(() =>
                            flushSync(() => setSelectedBiller(item)),
                          )
                        }
                        style={{
                          height: "auto",
                          width: "100%",
                          whiteSpace: "normal",
                          padding: "14px 8px",
                          borderRadius: 16,
                          border: `1px solid ${token.colorBorderSecondary}`,
                        }}
                      >
                        <Flex vertical align="center" gap={10}>
                          <Flex
                            align="center"
                            justify="center"
                            style={{
                              width: 48,
                              height: 48,
                              borderRadius: 12,
                              background: item.bg,
                              color: item.fg,
                              viewTransitionName: `bill-biller-${item.code}`,
                            }}
                          >
                            <item.icon style={{ fontSize: 24 }} />
                          </Flex>
                          <Typography.Text strong style={{ fontSize: 12 }}>
                            {item.name}
                          </Typography.Text>
                        </Flex>
                      </Button>
                    </Col>
                  ))}
                </Row>
              </Card>
            </Col>
          </Row>
        </Space>
      </div>
    </DashboardLayout>
  );
}
