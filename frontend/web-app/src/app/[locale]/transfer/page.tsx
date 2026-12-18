"use client";

import {
  Search,
  ChevronRight,
  PlusCircle,
  ArrowRight,
  Clock,
  Calendar as CalendarIcon,
  Zap,
  Truck,
  CheckCircle,
  AlertTriangle,
  Users,
  ShieldCheck,
  FileText,
} from "@/components/icons";
import { useTranslations } from "next-intl";
import {
  Button,
  Checkbox,
  DatePicker,
  Form,
  Input,
  Card,
  Modal,
  Space,
  Row,
  Col,
  Typography,
  Tag,
  theme,
} from "antd";
import PageHeader from "@/components/PageHeader";
import MoneyText from "@/components/MoneyText";
import dayjs from "dayjs";
import {
  transferSchema,
  type TransferRequest,
  type TransferType,
  type TransferScheduleType,
} from "@/types";
import { zodFieldRule } from "@/lib/zodForm";
import { compareCurrency, parseCurrencyExact } from "@/lib/currency";
import { generateUUID } from "@/lib/utils";
import { useState, useCallback, useMemo, useEffect, useRef } from "react";
import { flushSync } from "react-dom";
import { withViewTransition } from "@/lib/motion";
import { useBalance, useInitiateTransfer, useTransactions } from "@/hooks";
import { useAuthStore, useUIStore } from "@/stores";
import {
  useBeneficiaries,
  useCreateBeneficiary,
} from "@/hooks/useBeneficiaries";
import DashboardLayout from "@/components/DashboardLayout";
import { notify } from "@/lib/notify";
import { format } from "date-fns";
import { id } from "date-fns/locale";
import { formatCurrency, formatCurrencyWithoutSymbol } from "@/lib/currency";
import {
  ON_BRAND,
  ON_LIME,
} from "@/theme/tokens";
import { Link, useRouter } from "@/lib/navigation";

type TransferTypeMeta = {
  type: TransferType;
  icon: React.ComponentType<{ className?: string }>;
};

const TRANSFER_TYPE_META: TransferTypeMeta[] = [
  { type: "INTERNAL_TRANSFER", icon: Zap },
  { type: "BIFAST_TRANSFER", icon: Zap },
  { type: "SKN_TRANSFER", icon: Truck },
  { type: "RTGS_TRANSFER", icon: Clock },
];

const TRANSFER_TYPE_I18N: Record<
  TransferType,
  { labelKey: string; descKey: string; timeKey: string }
> = {
  INTERNAL_TRANSFER: {
    labelKey: "typeInternalLabel",
    descKey: "typeInternalDesc",
    timeKey: "typeTimeInstant",
  },
  BIFAST_TRANSFER: {
    labelKey: "typeBifastLabel",
    descKey: "typeBifastDesc",
    timeKey: "typeTimeInstant",
  },
  SKN_TRANSFER: {
    labelKey: "typeSknLabel",
    descKey: "typeSknDesc",
    timeKey: "typeTimeBusinessDay",
  },
  RTGS_TRANSFER: {
    labelKey: "typeRtgsLabel",
    descKey: "typeRtgsDesc",
    timeKey: "typeTimeInstant",
  },
};

const SCHEDULE_TYPE_META: { type: TransferScheduleType }[] = [
  { type: "NOW" },
  { type: "SCHEDULED" },
  { type: "RECURRING" },
];

const SCHEDULE_TYPE_I18N: Record<
  TransferScheduleType,
  { labelKey: string; descKey: string }
> = {
  NOW: { labelKey: "scheduleNowLabel", descKey: "scheduleNowDesc" },
  SCHEDULED: {
    labelKey: "scheduleScheduledLabel",
    descKey: "scheduleScheduledDesc",
  },
  RECURRING: {
    labelKey: "scheduleRecurringLabel",
    descKey: "scheduleRecurringDesc",
  },
};
export interface ReviewContact {
  name: string;
  initial: string;
  accountId: string;
}

/**
 * Resolve the review-screen recipient. Only a saved favorite/beneficiary
 * carries a verified name — a manually typed account id without a match
 * MUST NOT render as a name, or a mistyped digit produces a confident
 * review screen with no beneficiary verification.
 */
export function resolveReviewContact(
  contacts: ReviewContact[],
  selected: string | null,
  typedAccountId: string | null | undefined,
): ReviewContact | undefined {
  const accountId = selected ?? typedAccountId ?? "";
  return contacts.find((c) => c.accountId === accountId);
}

/** Authorize is allowed only when the recipient resolved to a saved contact. */
export function isVerifiedReviewContact(
  contact: ReviewContact | undefined,
): contact is ReviewContact {
  return contact !== undefined;
}

/**
 * Values captured when the user opens the review step. The form branch
 * unmounts at that point, so the review UI and the final submit read
 * from this snapshot instead of the live AntD store.
 */
export interface TransferReviewSnapshot {
  amount: string;
  toAccountId: string;
  description: string;
  scheduleType: string;
  scheduledAt?: string;
  recurringDay?: number;
  recurringMonth?: number;
  fromAccountId: string;
}

export default function TransferPage() {
  const t = useTranslations("transfers");
  const bcp47Locale = 'id-ID'; // Single-locale app (Indonesian only)
  const { token } = theme.useToken();
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const TRANSFER_TYPES = TRANSFER_TYPE_META.map((m) => ({
    ...m,
    label: t(TRANSFER_TYPE_I18N[m.type].labelKey),
    description: t(TRANSFER_TYPE_I18N[m.type].descKey),
    fee: t("typeFeeFree"),
    processingTime: t(TRANSFER_TYPE_I18N[m.type].timeKey),
  }));
  const SCHEDULE_TYPES = SCHEDULE_TYPE_META.map((m) => ({
    ...m,
    label: t(SCHEDULE_TYPE_I18N[m.type].labelKey),
    description: t(SCHEDULE_TYPE_I18N[m.type].descKey),
  }));
  const [selectedContact, setSelectedContact] = useState<string | null>(null);
  const [saveRecipient, setSaveRecipient] = useState(true);
  const [showReview, setShowReview] = useState(false);
  const [showSuccess, setShowSuccess] = useState(false);
  const [showBeneficiaryModal, setShowBeneficiaryModal] = useState(false);
  const [beneficiaryNickname, setBeneficiaryNickname] = useState("");
  const [beneficiaryAccountNumber, setBeneficiaryAccountNumber] = useState("");

  const openBeneficiaryModal = () => {
    setBeneficiaryNickname("");
    setBeneficiaryAccountNumber("");
    setShowBeneficiaryModal(true);
  };

  const closeBeneficiaryModal = () => {
    setShowBeneficiaryModal(false);
    setBeneficiaryNickname("");
    setBeneficiaryAccountNumber("");
  };
  // Snapshot of form values captured when the review step opens. The form
  // branch unmounts on review, and the AntD store does not survive the
  // swap reliably, so the review tree and submit read from this snapshot.
  const [reviewSnapshot, setReviewSnapshot] =
    useState<TransferReviewSnapshot | null>(null);
  // TRF-J-003: the confirm button is re-enabled for one frame once the
  // mutation settles, so a second click could fire a second transfer POST.
  // `isSubmittingRef` is the synchronous guard (isPending only flips on the
  // next render, so two clicks in the same tick both pass a state check);
  // `isSubmitLocked` mirrors it for the button's disabled state.
  const isSubmittingRef = useRef(false);
  const [isSubmitLocked, setIsSubmitLocked] = useState(false);
  // One transfer attempt = one idempotency key, scoped to the payload: a
  // duplicate submit of the same payload is deduped server-side, while a
  // changed amount/recipient gets a fresh key (the server rejects a reused
  // key with a different body).
  const transferAttemptRef = useRef<{ key: string; fingerprint: string } | null>(
    null,
  );
  const accountId = useAuthStore((state) => state.accountId);
  const transferMutation = useInitiateTransfer();
  const createBeneficiary = useCreateBeneficiary(accountId ?? "");
  const router = useRouter();

  const { data: beneficiaries } = useBeneficiaries(accountId || undefined);
  const { data: balance } = useBalance(accountId || undefined);
  const { data: recentTransactions } = useTransactions(
    accountId || undefined,
  );
  const recentContacts: Array<{
    name: string;
    initial: string;
    accountId: string;
  }> = (beneficiaries ?? []).map((b) => ({
    name: b.nickname || b.accountName || b.accountNumber.slice(-4),
    initial: (b.nickname || b.accountName || "B").charAt(0).toUpperCase(),
    accountId: b.accountNumber,
  }));

  const [form] = Form.useForm<TransferRequest>();
  const rule = (field: string) => zodFieldRule(form, transferSchema, field);
  // Review submit happens with the form branch unmounted, so the store is
  // empty there; prefer the snapshot captured when review opened. Enter-key
  // submit from the form branch still falls back to the store values.
  const onValid = (values: TransferRequest) =>
    onSubmit(
      (reviewSnapshot ?? transferSchema.parse(values)) as TransferRequest,
    );

  const amount = Form.useWatch("amount", form) ?? "0";
  const transferType =
    Form.useWatch("transferType", form) ?? "INTERNAL_TRANSFER";
  const scheduleType = Form.useWatch("scheduleType", form) ?? "NOW";
  const toAccountId = Form.useWatch("toAccountId", form);
  const description = Form.useWatch("description", form);
  const scheduledAt = Form.useWatch("scheduledAt", form);
  const recurringDay = Form.useWatch("recurringDay", form);
  const recurringMonth = Form.useWatch("recurringMonth", form);

  // TRF-SUBMIT-001: sender must default from the session account so typing a
  // recipient manually (no favorite contact) still passes schema validation.
  useEffect(() => {
    if (accountId) form.setFieldsValue({ fromAccountId: accountId });
  }, [accountId, form]);

  const handleContactSelect = (contact: {
    name: string;
    accountId: string;
  }) => {
    setSelectedContact(contact.accountId);
    form.setFieldsValue({
      toAccountId: contact.accountId,
      fromAccountId: accountId || "",
    });
  };

  const handleBeneficiarySubmit = () => {
    const accountNumber = beneficiaryAccountNumber.trim();
    if (!/^\d{10,20}$/.test(accountNumber)) {
      notify.warning(t("toastBeneficiaryInvalid"));
      return;
    }
    createBeneficiary.mutate(
      {
        bankCode: "PAYU",
        accountNumber,
        nickname: beneficiaryNickname.trim() || undefined,
      },
      {
        onSuccess: () => {
          notify.success(t("toastBeneficiaryAdded"));
          setBeneficiaryNickname("");
          setBeneficiaryAccountNumber("");
          setShowBeneficiaryModal(false);
        },
        onError: () => notify.error(t("toastBeneficiaryAddFailed")),
      },
    );
  };

  const handleAmountChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const rawValue = e.target.value.replace(/\D/g, "");
    form.setFieldsValue({ amount: rawValue || "0" });
  };

  const formattedAmount =
    amount === "0" ? "" : formatCurrencyWithoutSymbol(amount);

  const onSubmit = (data: TransferRequest) => {
    // TRF-J-003: a second submit of the same attempt must never reach the API.
    if (isSubmittingRef.current) return;
    const src = reviewSnapshot ?? data;
    // Scheduled/recurring are handled by the dedicated scheduled-transfers
    // endpoint; the transfer contract rejects those fields, so they are not
    // forwarded here (scheduleType only drives the success message).
    const senderAccountId = src.fromAccountId || accountId || "";
    const amount = parseCurrencyExact(src.amount);
    const type = data.transferType || "INTERNAL_TRANSFER";
    const fingerprint = `${senderAccountId}|${src.toAccountId}|${amount}|${type}`;
    if (
      !transferAttemptRef.current ||
      transferAttemptRef.current.fingerprint !== fingerprint
    ) {
      transferAttemptRef.current = { key: generateUUID(), fingerprint };
    }
    isSubmittingRef.current = true;
    setIsSubmitLocked(true);
    transferMutation.mutate(
      {
        senderAccountId,
        recipientAccountNumber: src.toAccountId,
        amount,
        description: src.description || "",
        type,
        idempotencyKey: transferAttemptRef.current.key,
      },
      {
        onSuccess: () => {
          const message =
            src.scheduleType === "NOW"
              ? t("toastSuccessNow")
              : src.scheduleType === "SCHEDULED"
                ? t("toastSuccessScheduled")
                : t("toastSuccessRecurring");
          notify.success(message);
          // The review branch renders before the success branch, so the
          // review flag must be cleared or the success screen never shows.
          withViewTransition(() => {
            flushSync(() => {
              setShowReview(false);
              setShowSuccess(true);
            });
          });
          // The attempt is done: the next transfer is a new logical operation
          // and must get its own idempotency key.
          transferAttemptRef.current = null;
          // The "save recipient" checkbox persists a new beneficiary only
          // when the recipient is not already in the saved list.
          if (
            saveRecipient &&
            src.toAccountId &&
            !recentContacts.some((c) => c.accountId === src.toAccountId)
          ) {
            createBeneficiary.mutate({
              bankCode: "PAYU",
              accountNumber: src.toAccountId,
            });
          }
        },
        onError: () => {
          // Retry is allowed: the same key is reused, so a transfer that did
          // reach the server is returned instead of executed twice.
          isSubmittingRef.current = false;
          setIsSubmitLocked(false);
          notify.error(t("toastFailed"));
        },
      },
    );
  };

  // Memoize form values for review to prevent React Compiler warnings
  const formValues = useMemo(
    () => ({
      amount,
      toAccountId,
      description,
      scheduleType,
      scheduledAt,
      recurringDay,
      recurringMonth,
      fromAccountId: accountId || "",
    }),
    [
      amount,
      toAccountId,
      description,
      scheduleType,
      scheduledAt,
      recurringDay,
      recurringMonth,
      accountId,
    ],
  );

  const handleReview = useCallback(() => {
    if (
      !formValues.toAccountId ||
      compareCurrency((formValues.amount ?? "0") as string, "0" as string) <= 0
    ) {
      notify.warning(t("toastRecipientAmountRequired"));
      return;
    }

    if (formValues.scheduleType === "SCHEDULED" && !formValues.scheduledAt) {
      notify.warning(t("toastDateRequired"));
      return;
    }

    if (
      formValues.scheduleType === "RECURRING" &&
      (!formValues.recurringDay || !formValues.recurringMonth)
    ) {
      notify.warning(t("toastRecurringRequired"));
      return;
    }

    withViewTransition(() => {
      flushSync(() => {
        setReviewSnapshot(formValues as TransferReviewSnapshot);
        setShowReview(true);
      });
    });
  }, [formValues, t]);

  const selectedTransferType = TRANSFER_TYPES.find(
    (t) => t.type === transferType,
  );

  // Recipient resolution for the form's "Nama penerima" field: only a saved
  // beneficiary carries a verified name.
  const currentContact = resolveReviewContact(
    recentContacts,
    selectedContact,
    toAccountId,
  );

  if (showReview) {
    const rv: TransferReviewSnapshot = reviewSnapshot ?? {
      amount,
      toAccountId: toAccountId ?? "",
      description: description ?? "",
      scheduleType,
      scheduledAt,
      recurringDay,
      recurringMonth,
      fromAccountId: accountId || "",
    };
    const reviewAccountId = selectedContact ?? rv.toAccountId ?? "";
    const selectedContactData = resolveReviewContact(
      recentContacts,
      selectedContact,
      rv.toAccountId,
    );
    const isRecipientVerified = isVerifiedReviewContact(selectedContactData);
    const selectedScheduleType = SCHEDULE_TYPES.find(
      (s) => s.type === scheduleType,
    );
    const TransferTypeIcon = selectedTransferType?.icon || Zap;

    return (
      <DashboardLayout>
        <Form
          form={form}
          onFinish={onValid}
          layout="vertical"
          style={{ width: "100%" }}
        >
          <div className="overflow-x-hidden">
            <Space orientation="vertical" size={16}>
              <Space size={16}>
                <Button
                  type="default"
                  data-testid="back-from-review-button"
                  onClick={() =>
                    withViewTransition(() =>
                      flushSync(() => setShowReview(false)),
                    )
                  }
                  size="large"
                  aria-label="Kembali"
                >
                  <ChevronRight
                    style={{
                      width: 24,
                      height: 24,
                      transform: "rotate(180deg)",
                    }}
                  />
                </Button>
              </Space>

              <Card style={{ width: "100%", viewTransitionName: "transfer-surface" }}>
                <Row
                  gutter={[16, 16]}
                  justify="space-between"
                  align="middle"
                  style={{ marginBottom: 32, paddingBottom: 32 }}
                >
                  <Col xs={24} md={12}>
                    <Space size={16}>
                      <div
                        style={{
                          width: 80,
                          height: 80,
                          borderRadius: 24,
                          display: "flex",
                          alignItems: "center",
                          justifyContent: "center",
                          fontWeight: 600,
                          fontSize: "1.875rem",
                          // A-01: antd tint pairs (guard: antd-theme.test.tsx), not legacy hsl vars
                          backgroundColor: isRecipientVerified
                            ? token.colorPrimaryBg
                            : token.colorFillTertiary,
                          color: isRecipientVerified
                            ? token.colorText
                            : token.colorTextSecondary,
                        }}
                        aria-hidden={!isRecipientVerified}
                      >
                        {selectedContactData?.initial ?? "?"}
                      </div>
                      <div>
                        <Typography.Text
                          type="secondary"
                          strong
                          style={{ display: "block", marginBottom: 4 }}
                        >
                          Kepada Penerima
                        </Typography.Text>
                        {isRecipientVerified ? (
                          <>
                            <Typography.Title
                              level={2}
                              style={{ marginBottom: 0 }}
                            >
                              {selectedContactData.name}
                            </Typography.Title>
                            <Typography.Text
                              strong
                              style={{ display: "block", marginTop: 4 }}
                            >
                              ID Akun: {reviewAccountId}
                            </Typography.Text>
                          </>
                        ) : (
                          <>
                            <Typography.Title
                              level={2}
                              style={{ marginBottom: 0 }}
                            >
                              Penerima belum terverifikasi
                            </Typography.Title>
                            <Typography.Text
                              strong
                              type="danger"
                              style={{ display: "block", marginTop: 4 }}
                              id="recipient-verification-alert"
                              role="alert"
                            >
                              <AlertTriangle
                                aria-hidden
                                style={{ marginRight: 8, verticalAlign: -2 }}
                              />
                              ID Akun {reviewAccountId || "-"} tidak cocok
                              dengan penerima tersimpan. Cek kembali nomornya
                              atau tambahkan sebagai penerima favorit.
                            </Typography.Text>
                          </>
                        )}
                      </div>
                    </Space>
                  </Col>
                  <Col xs={24} md={12} style={{ textAlign: "right" }}>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{ display: "block", marginBottom: 4 }}
                    >
                      Jumlah Transfer
                    </Typography.Text>
                    <div className="animate-amount-settle">
                      <MoneyText amount={rv.amount} size="display" direction="out" />
                    </div>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{ display: "block", marginTop: 8 }}
                    >
                      Mata Uang IDR
                    </Typography.Text>
                  </Col>
                </Row>
              </Card>

              <Row gutter={[16, 16]} style={{ marginBottom: 24 }}>
                  <Col xs={24} md={8}>
                    <Card>
                      <Space
                        size={8}
                        style={{ display: "block", marginBottom: 8 }}
                      >
                        <TransferTypeIcon
                          style={{
                            width: 16,
                            height: 16,
                            color: token.colorPrimaryText,
                          }}
                        />
                        <Typography.Text type="secondary" strong>
                          Tipe Transfer
                        </Typography.Text>
                      </Space>
                      <Typography.Text
                        strong
                        style={{ display: "block", fontSize: "0.875rem" }}
                      >
                        {selectedTransferType?.label}
                      </Typography.Text>
                      <Typography.Text
                        type="secondary"
                        style={{
                          display: "block",
                          fontSize: "0.75rem",
                          marginTop: 4,
                        }}
                      >
                        {selectedTransferType?.processingTime}
                      </Typography.Text>
                    </Card>
                  </Col>
                  <Col xs={24} md={8}>
                    <Card>
                      <Typography.Text
                        type="secondary"
                        strong
                        style={{ display: "block", marginBottom: 8 }}
                      >
                        Biaya Transfer
                      </Typography.Text>
                      <Typography.Text
                        strong
                        style={{ display: "block", fontSize: "0.875rem" }}
                      >
                        {selectedTransferType?.fee}
                      </Typography.Text>
                    </Card>
                  </Col>
                  <Col xs={24} md={8}>
                    <Card>
                      <Space
                        size={8}
                        style={{ display: "block", marginBottom: 8 }}
                      >
                        {scheduleType !== "NOW" && (
                          <CalendarIcon
                            style={{
                              width: 16,
                              height: 16,
                              color: token.colorPrimaryText,
                            }}
                          />
                        )}
                        <Typography.Text type="secondary" strong>
                          Jadwal
                        </Typography.Text>
                      </Space>
                      <Typography.Text
                        strong
                        style={{ display: "block", fontSize: "0.875rem" }}
                      >
                        {selectedScheduleType?.label}
                      </Typography.Text>
                      {scheduleType === "SCHEDULED" && scheduledAt && (
                        <Typography.Text
                          type="secondary"
                          style={{
                            display: "block",
                            fontSize: "0.75rem",
                            marginTop: 4,
                          }}
                        >
                          {format(new Date(scheduledAt), "PPP", { locale: id })}
                        </Typography.Text>
                      )}
                      {scheduleType === "RECURRING" && (
                        <Typography.Text
                          type="secondary"
                          style={{
                            display: "block",
                            fontSize: "0.75rem",
                            marginTop: 4,
                          }}
                        >
                          Tanggal {recurringDay || "-"}-
                          {recurringMonth || "setiap bulan"}
                        </Typography.Text>
                      )}
                    </Card>
                  </Col>
                </Row>

                <Row gutter={[16, 16]}>
                  <Col xs={24} md={12}>
                    <Card>
                      <Typography.Text
                        type="secondary"
                        strong
                        style={{ display: "block", marginBottom: 8 }}
                      >
                        Kantong Sumber
                      </Typography.Text>
                      <Typography.Text
                        strong
                        style={{ display: "block", fontSize: "1.125rem" }}
                      >
                        Kantong Utama Cair
                      </Typography.Text>
                      <Typography.Text
                        strong
                        style={{
                          display: "block",
                          color: token.colorPrimaryText,
                          marginTop: 8,
                        }}
                      >
                        Saldo:{" "}
                        {balance
                          ? formatCurrency(balance.availableBalance, {
                              locale: bcp47Locale,
                            })
                          : "-"}
                      </Typography.Text>
                    </Card>
                  </Col>
                  {rv.description && (
                    <Col xs={24} md={12}>
                      <Card>
                        <Typography.Text
                          type="secondary"
                          strong
                          style={{ display: "block", marginBottom: 8 }}
                        >
                          Pesan Konfirmasi
                        </Typography.Text>
                        <Typography.Text
                          strong
                          style={{ display: "block", fontSize: "1.125rem" }}
                        >
                          &quot;{description}&quot;
                        </Typography.Text>
                      </Card>
                    </Col>
                  )}
                </Row>

              <Button
                type="primary"
                htmlType="submit"
                data-testid="confirm-transfer-button"
                disabled={
                  transferMutation.isPending ||
                  isSubmitLocked ||
                  !isRecipientVerified
                }
                aria-describedby={
                  isRecipientVerified
                    ? undefined
                    : "recipient-verification-alert"
                }
                block
                size="large"
              >
                {transferMutation.isPending ? t("validating") : t("confirmButton")}
              </Button>
            </Space>
          </div>
        </Form>
      </DashboardLayout>
    );
  }
  if (showSuccess) {
    const successSnapshot = reviewSnapshot;
    const successContact = resolveReviewContact(
      recentContacts,
      selectedContact,
      successSnapshot?.toAccountId ?? formValues.toAccountId,
    );
    const successSchedule = SCHEDULE_TYPES.find((s) => s.type === scheduleType);
    const now = new Date();

    const handleTransferAgain = () => {
      withViewTransition(() =>
        flushSync(() => {
          form.setFieldsValue({ amount: "0", description: "" });
          setSelectedContact(null);
          setShowSuccess(false);
        }),
      );
      isSubmittingRef.current = false;
      setIsSubmitLocked(false);
      transferAttemptRef.current = null;
    };

    return (
      <DashboardLayout>
        <div className="overflow-x-hidden">
          <div
            style={{
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
              minHeight: "60vh",
              padding: "48px 16px",
            }}
          >
            <div
              className="animate-seal-lock will-change-transform"
              style={{ marginBottom: 32 }}
            >
              <div
                style={{
                  width: 96,
                  height: 96,
                  borderRadius: "50%",
                  backgroundColor: token.colorPrimaryBg,
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "center",
                }}
              >
                <CheckCircle className="w-14 h-14 text-primary" />
              </div>
            </div>

            <Typography.Title
              level={2}
              style={{ textAlign: "center", marginBottom: 8 }}
            >
              Transfer Berhasil!
            </Typography.Title>
            <Typography.Text
              type="secondary"
              style={{
                textAlign: "center",
                display: "block",
                marginBottom: 32,
              }}
            >
              {successSchedule?.label === "Sekarang"
                ? "Dana telah dikirim ke penerima"
                : successSchedule?.label === "Terjadwal"
                  ? "Transfer terjadwal telah diatur"
                  : "Transfer berulang telah diatur"}
            </Typography.Text>

            <Card
              style={{
                width: "100%",
                maxWidth: 448,
                viewTransitionName: "transfer-surface",
              }}
            >
              <Space
                orientation="vertical"
                size={16}
                className="animate-receipt-unfold"
                style={{ width: "100%" }}
              >
                <Space size={16} style={{ paddingBottom: 24 }}>
                  <div
                    style={{
                      width: 56,
                      height: 56,
                      borderRadius: 24,
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "center",
                      fontWeight: 600,
                      fontSize: "1.25rem",
                      backgroundColor: successContact
                        ? token.colorPrimaryBg
                        : token.colorFillTertiary,
                      color: successContact
                        ? token.colorText
                        : token.colorTextSecondary,
                    }}
                  >
                    {successContact?.initial || "?"}
                  </div>
                  <div>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{ display: "block", marginBottom: 4 }}
                    >
                      Penerima
                    </Typography.Text>
                    <Typography.Text
                      strong
                      style={{ display: "block", fontSize: "1.125rem" }}
                    >
                      {successContact?.name || "-"}
                    </Typography.Text>
                    <Typography.Text
                      type="secondary"
                      style={{ display: "block", fontSize: "0.75rem" }}
                    >
                      {successSnapshot?.toAccountId || "-"}
                    </Typography.Text>
                  </div>
                </Space>

                <div style={{ textAlign: "center" }}>
                  <Typography.Text
                    type="secondary"
                    strong
                    style={{ display: "block", marginBottom: 8 }}
                  >
                    Jumlah Transfer
                  </Typography.Text>
                  <div className="animate-amount-settle">
                    <MoneyText
                      amount={successSnapshot?.amount ?? "0"}
                      size="display"
                      direction="out"
                    />
                  </div>
                </div>

                <Row gutter={[16, 16]} style={{ paddingTop: 16 }}>
                  <Col span={12}>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{ display: "block", marginBottom: 4 }}
                    >
                      Tipe Transfer
                    </Typography.Text>
                    <Typography.Text
                      strong
                      style={{ display: "block", fontSize: "0.875rem" }}
                    >
                      {selectedTransferType?.label || "-"}
                    </Typography.Text>
                  </Col>
                  <Col span={12} style={{ textAlign: "right" }}>
                    <Typography.Text
                      type="secondary"
                      strong
                      style={{ display: "block", marginBottom: 4 }}
                    >
                      Waktu
                    </Typography.Text>
                    <Typography.Text
                      strong
                      style={{ display: "block", fontSize: "0.875rem" }}
                    >
                      {format(now, "dd MMM yyyy, HH:mm", { locale: id })}
                    </Typography.Text>
                  </Col>
                </Row>
              </Space>
            </Card>

            <Space
              orientation="vertical"
              size={16}
              style={{ width: "100%", maxWidth: 448, marginTop: 32 }}
            >
              <Button
                type="primary"
                onClick={handleTransferAgain}
                data-testid="transfer-again-button"
                block
                size="large"
              >
                Transfer Lagi
              </Button>
              <Button
                type="default"
                onClick={() => router.push("/dashboard")}
                data-testid="back-to-dashboard-button"
                block
                size="large"
              >
                Kembali ke Dashboard
              </Button>
            </Space>
          </div>
        </div>
      </DashboardLayout>
    );
  }

  return (
    <DashboardLayout>
      <div className="overflow-x-hidden">
        <Space orientation="vertical" size={16}>
          <PageHeader
            title={t("title")}
            subtitle={t("subtitle")}
            actions={
              <Button type="text" size="small"
                onClick={() =>
                  document
                    .getElementById("transfer-saved-recipients")
                    ?.scrollIntoView({ behavior: "smooth", block: "start" })
                }
              >
                <Users style={{ marginRight: 8 }} /> {t("savedRecipients")}
              </Button>
            }
          />

          <Row gutter={[16, 16]}>
            <Col xs={24} lg={14}>
              <Space orientation="vertical" size={16} style={{ width: "100%" }}>
                <Form
                  form={form}
                  onFinish={onValid}
                  initialValues={{
                    amount: "0",
                    transferType: "INTERNAL_TRANSFER",
                    scheduleType: "NOW",
                  }}
                  layout="vertical"
                >
                  <Form.Item
                    name="transferType"
                    rules={[rule("transferType")]}
                    validateTrigger="onBlur"
                    style={{ marginBottom: 0 }}
                  >
                    <Input type="hidden" aria-hidden tabIndex={-1} />
                  </Form.Item>
                  <Form.Item
                    name="scheduleType"
                    rules={[rule("scheduleType")]}
                    validateTrigger="onBlur"
                    style={{ marginBottom: 0 }}
                  >
                    <Input type="hidden" aria-hidden tabIndex={-1} />
                  </Form.Item>
                  <Form.Item
                    name="fromAccountId"
                    rules={[rule("fromAccountId")]}
                    validateTrigger="onBlur"
                    style={{ marginBottom: 0 }}
                  >
                    <Input type="hidden" aria-hidden tabIndex={-1} />
                  </Form.Item>
                  <Card
                    style={{ viewTransitionName: "transfer-surface" }}
                    title={
                      <div>
                        <Typography.Title
                          level={2}
                          style={{ margin: 0, fontSize: 18 }}
                        >
                          {t("detailTitle")}
                        </Typography.Title>
                        <Typography.Text
                          type="secondary"
                          style={{ fontSize: 13 }}
                        >
                          {t("detailSubtitle")}
                        </Typography.Text>
                      </div>
                    }
                    extra={
                      <Tag color="success" style={{ marginInlineEnd: 0 }}>
                        {t("snapBadge")}
                      </Tag>
                    }
                  >
                    <Typography.Text
                      strong
                      style={{ display: "block", marginBottom: 16 }}
                    >
                      Pilih Metode Transfer
                    </Typography.Text>
                    <Row
                      gutter={[16, 16]}
                      role="radiogroup"
                      aria-label="Pilih Metode Transfer"
                    >
                      {TRANSFER_TYPES.map((t) => {
                        const Icon = t.icon;
                        const isSelected = transferType === t.type;
                        return (
                          <Col xs={24} sm={12} key={t.type}>
                            <Button
                              type="text"
                              htmlType="button"
                              role="radio"
                              aria-checked={isSelected}
                              onClick={() =>
                                form.setFieldsValue({ transferType: t.type })
                              }
                              data-testid={`transfer-type-${t.type.toLowerCase()}`}
                              style={{
                                display: "flex",
                                flexDirection: "row",
                                alignItems: "center",
                                gap: 8,
                                borderRadius: 12,
                                width: "100%",
                                height: "auto",
                                border: isSelected
                                  ? `2px solid ${token.colorPrimaryText}`
                                  : "2px solid transparent",
                                transition: "all 0.2s",
                                ...(isSelected
                                  ? { backgroundColor: token.colorPrimaryBg }
                                  : { backgroundColor: token.colorFillTertiary }),
                              }}
                            >
                              <Row justify="space-between" align="top">
                                <div
                                  style={{
                                    width: 32,
                                    height: 32,
                                    borderRadius: 8,
                                    display: "flex",
                                    alignItems: "center",
                                    ...(isSelected
                                      ? {
                                          backgroundColor: token.colorPrimaryBg,
                                          color: token.colorPrimaryText,
                                        }
                                      : {
                                          backgroundColor: token.colorFillTertiary,
                                          color: token.colorTextSecondary,
                                        }),
                                  }}
                                >
                                  <div
                                    style={{
                                      width: 20,
                                      height: 20,
                                      display: "flex",
                                      alignItems: "center",
                                      justifyContent: "center",
                                    }}
                                  >
                                    <Icon className="h-5 w-5" />
                                </div>
                                </div>
                                {isSelected && (
                                  <div
                                    style={{
                                      width: 8,
                                      height: 8,
                                      backgroundColor: token.colorPrimary,
                                      borderRadius: "50%",
                                    }}
                                  />
                                )}
                              </Row>
                              <div style={{ textAlign: "left" }}>
                                <Typography.Text
                                  strong
                                  style={{
                                    display: "block",
                                    fontSize: "0.875rem",
                                    marginBottom: 4,
                                  }}
                                >
                                  {t.label}
                                </Typography.Text>
                                <Typography.Text
                                  type="secondary"
                                  style={{
                                    display: "block",
                                    fontSize: "0.75rem",
                                    marginBottom: 8,
                                    // On the selected tile the background is the
                                    // lime tint: the secondary ink is too dim
                                    // there, so it takes the primary ink.
                                    color: isSelected ? token.colorText : undefined,
                                  }}
                                >
                                  {t.description}
                                </Typography.Text>
                                <Space size={8}>
                                  <Tag>{t.fee}</Tag>
                                  <Tag>{t.processingTime}</Tag>
                                </Space>
                              </div>
                            </Button>
                          </Col>
                        );
                      })}
                    </Row>
                  </Card>

                  <Card>
                    <Typography.Text
                      strong
                      style={{ display: "block", marginBottom: 16 }}
                    >
                      Jadwal Transfer
                    </Typography.Text>
                    <Row
                      gutter={[16, 16]}
                      role="radiogroup"
                      aria-label="Jadwal Transfer"
                    >
                      {SCHEDULE_TYPES.map((s) => {
                        const isSelected = scheduleType === s.type;
                        return (
                          <Col xs={24} sm={8} key={s.type}>
                            <Button
                              type="text"
                              htmlType="button"
                              role="radio"
                              aria-checked={isSelected}
                              onClick={() =>
                                form.setFieldsValue({ scheduleType: s.type })
                              }
                              data-testid={`schedule-type-${s.type.toLowerCase()}`}
                              style={{
                                display: "flex",
                                flexDirection: "row",
                                alignItems: "center",
                                gap: 8,
                                padding: 16,
                                borderRadius: 12,
                                width: "100%",
                                height: "auto",
                                border: isSelected
                                  ? `2px solid ${token.colorPrimaryText}`
                                  : "2px solid transparent",
                                transition: "all 0.2s",
                                ...(isSelected
                                  ? { backgroundColor: token.colorPrimaryBg }
                                  : { backgroundColor: token.colorFillTertiary }),
                              }}
                            >
                              <Row justify="space-between" align="middle">
                                {s.type !== "NOW" && (
                                  <div
                                    style={{
                                      width: 40,
                                      height: 40,
                                      borderRadius: 8,
                                      display: "flex",
                                      alignItems: "center",
                                      justifyContent: "center",
                                      ...(isSelected
                                        ? {
                                            backgroundColor: token.colorPrimaryBg,
                                            color: token.colorPrimaryText,
                                          }
                                        : {
                                            backgroundColor: token.colorFillTertiary,
                                            color: token.colorTextSecondary,
                                          }),
                                    }}
                                  >
                                    {s.type === "SCHEDULED" ? (
                                      <CalendarIcon
                                        style={{ width: 20, height: 20 }}
                                      />
                                    ) : (
                                      <Clock
                                        style={{ width: 20, height: 20 }}
                                      />
                                    )}
                                  </div>
                                )}
                                {isSelected && (
                                  <div
                                    style={{
                                      marginLeft: "auto",
                                      width: 8,
                                      height: 8,
                                      backgroundColor: token.colorPrimary,
                                      borderRadius: "50%",
                                    }}
                                  />
                                )}
                              </Row>
                              <div style={{ textAlign: "left" }}>
                                <Typography.Text
                                  strong
                                  style={{
                                    display: "block",
                                    fontSize: "0.875rem",
                                    marginBottom: 4,
                                  }}
                                >
                                  {s.label}
                                </Typography.Text>
                                <Typography.Text
                                  type="secondary"
                                  style={{
                                    display: "block",
                                    fontSize: "0.75rem",
                                  }}
                                >
                                  {s.description}
                                </Typography.Text>
                              </div>
                            </Button>
                          </Col>
                        );
                      })}
                    </Row>
                  </Card>

                  {scheduleType === "SCHEDULED" && (
                    <Card style={{ marginTop: 24 }}>
                      <Form.Item
                        name="scheduledAt"
                        rules={[rule("scheduledAt")]}
                        style={{ marginBottom: 0 }}
                        label={
                          <label
                            htmlFor="transfer-scheduled-at"
                            style={{
                              fontSize: "0.75rem",
                              fontWeight: 600,
                              color: token.colorTextSecondary,
                              letterSpacing: "0.1em",
                              textTransform: "uppercase",
                              marginBottom: 12,
                              display: "block",
                            }}
                          >
                            Tanggal Transfer
                          </label>
                        }
                      >
                        <DatePicker
                          id="transfer-scheduled-at"
                          style={{
                            width: "100%",
                            height: 64,
                            borderRadius: 12,
                            fontWeight: 600,
                          }}
                          placeholder="Pilih Tanggal Transfer"
                          format="DD MMM YYYY"
                          disabledDate={(current) =>
                            current && current < dayjs().startOf("day")
                          }
                          onChange={(date) =>
                            form.setFieldsValue({
                              scheduledAt: date
                                ? date.toDate().toISOString()
                                : undefined,
                            })
                          }
                        />
                      </Form.Item>
                    </Card>
                  )}

                  {scheduleType === "RECURRING" && (
                    <Space
                      orientation="vertical"
                      size={16}
                      className="animate-fade-in"
                      style={{ marginTop: 24 }}
                    >
                      <Space orientation="vertical" size={16}>
                        <Typography.Text
                          type="secondary"
                          strong
                          style={{ display: "block", marginLeft: 8 }}
                          id="recurring-day-label"
                        >
                          Pilih Tanggal Tagihan / Transfer
                        </Typography.Text>
                        <Form.Item
                          name="recurringDay"
                          rules={[rule("recurringDay")]}
                          validateTrigger="onBlur"
                          style={{ marginBottom: 0 }}
                        >
                          <Input type="hidden" aria-hidden tabIndex={-1} />
                        </Form.Item>
                        <div
                          style={{
                            display: "grid",
                            gridTemplateColumns:
                              "repeat(auto-fill, minmax(44px, 1fr))",
                            gap: 8,
                            backgroundColor: token.colorFillQuaternary,
                            padding: 16,
                            borderRadius: 12,
                            border: `1px solid ${token.colorBorderSecondary}`,
                            maxHeight: 220,
                            overflowY: "auto",
                          }}
                          role="radiogroup"
                          aria-labelledby="recurring-day-label"
                        >
                          {Array.from({ length: 31 }, (_, i) => i + 1).map(
                            (d) => (
                              <Button
                                key={d}
                                type="text"
                                htmlType="button"
                                role="radio"
                                aria-checked={recurringDay === d}
                                aria-label={`Tanggal ${d}`}
                                onClick={() =>
                                  form.setFieldsValue({ recurringDay: d })
                                }
                                style={{
                                  aspectRatio: "1",
                                  minHeight: 44,
                                  minWidth: 44,
                                  borderRadius: 12,
                                  display: "flex",
                                  alignItems: "center",
                                  justifyContent: "center",
                                  fontWeight: 600,
                                  fontSize: "0.875rem",
                                  ...(recurringDay === d
                                    ? {
                                        backgroundColor: token.colorPrimary,
                                        color: onPrimary,
                                      }
                                    : {
                                        backgroundColor: token.colorBgContainer,
                                        color: token.colorTextSecondary,
                                      }),
                                }}
                              >
                                {d}
                              </Button>
                            ),
                          )}
                        </div>
                      </Space>

                      <Space orientation="vertical" size={16}>
                        <Row
                          justify="space-between"
                          align="middle"
                          style={{ marginLeft: 8 }}
                        >
                          <Typography.Text
                            type="secondary"
                            strong
                            id="recurring-month-label"
                          >
                            Pilih Bulan (Opsional)
                          </Typography.Text>
                          <Button
                            type="link"
                            htmlType="button"
                            onClick={() =>
                              form.setFieldsValue({ recurringMonth: undefined })
                            }
                            style={{
                              fontSize: "0.75rem",
                              fontWeight: 600,
                              color: token.colorPrimaryText,
                              letterSpacing: "0.1em",
                              textTransform: "uppercase",
                            }}
                          >
                            Reset ke Setiap Bulan
                          </Button>
                        </Row>
                        <Form.Item
                          name="recurringMonth"
                          rules={[rule("recurringMonth")]}
                          validateTrigger="onBlur"
                          style={{ marginBottom: 0 }}
                        >
                          <Input type="hidden" aria-hidden tabIndex={-1} />
                        </Form.Item>
                        <div
                          style={{
                            display: "grid",
                            gridTemplateColumns:
                              "repeat(auto-fill, minmax(64px, 1fr))",
                            gap: 8,
                            backgroundColor: token.colorFillQuaternary,
                            padding: 16,
                            borderRadius: 12,
                            border: `1px solid ${token.colorBorderSecondary}`,
                          }}
                          role="radiogroup"
                          aria-labelledby="recurring-month-label"
                        >
                          {[
                            "JAN",
                            "FEB",
                            "MAR",
                            "APR",
                            "MEI",
                            "JUN",
                            "JUL",
                            "AGU",
                            "SEP",
                            "OKT",
                            "NOV",
                            "DES",
                          ].map((m, idx) => {
                            const val = idx + 1;
                            return (
                              <Button
                                key={m}
                                type="text"
                                htmlType="button"
                                role="radio"
                                aria-checked={recurringMonth === val}
                                aria-label={`Bulan ${m}`}
                                onClick={() =>
                                  form.setFieldsValue({ recurringMonth: val })
                                }
                                style={{
                                  padding: "16px 0",
                                  borderRadius: 12,
                                  display: "flex",
                                  alignItems: "center",
                                  justifyContent: "center",
                                  fontWeight: 600,
                                  fontSize: "0.75rem",
                                  letterSpacing: "0.1em",
                                  ...(recurringMonth === val
                                    ? {
                                        backgroundColor: token.colorPrimary,
                                        color: onPrimary,
                                      }
                                    : {
                                        backgroundColor: token.colorBgContainer,
                                        color: token.colorTextSecondary,
                                      }),
                                }}
                              >
                                {m}
                              </Button>
                            );
                          })}
                        </div>
                      </Space>
                    </Space>
                  )}

                  <Form.Item
                    name="toAccountId"
                    label={
                      <label htmlFor="transfer-recipient">
                        {t("recipientNumberLabel")}
                      </label>
                    }
                    rules={[rule("toAccountId")]}
                    validateTrigger="onBlur"
                    required
                  >
                    <Input
                      id="transfer-recipient"
                      data-testid="recipient-account-input"
                      type="text"
                      placeholder="Masukkan ID Akun atau Nomor Rekening"
                      aria-required="true"
                      prefix={<Search aria-hidden />}
                      style={{
                        height: 64,
                        fontSize: "1.125rem",
                      }}
                    />
                  </Form.Item>

                  <div style={{ marginBottom: 24 }}>
                    <label
                      htmlFor="transfer-recipient-name"
                      style={{
                        display: "block",
                        marginBottom: 8,
                        fontWeight: 500,
                      }}
                    >
                      {t("recipientNameLabel")}
                    </label>
                    <Input
                      id="transfer-recipient-name"
                      readOnly
                      value={
                        currentContact?.name ?? t("recipientUnverifiedLabel")
                      }
                      aria-describedby="transfer-recipient-name-hint"
                      style={{ height: 48 }}
                    />
                    <Typography.Text
                      id="transfer-recipient-name-hint"
                      type={currentContact ? "success" : "secondary"}
                      style={{ display: "block", marginTop: 6, fontSize: 12 }}
                    >
                      {currentContact
                        ? t("recipientVerifiedLabel")
                        : t("recipientUnverifiedLabel")}
                    </Typography.Text>
                  </div>

                  <Card style={{ position: "relative" }}>

                    <Row
                      justify="space-between"
                      align="middle"
                      gutter={[8, 8]}
                      style={{
                        marginBottom: 24,
                        position: "relative",
                        zIndex: 10,
                      }}
                    >
                      <Typography.Text type="secondary" strong>
                        Nominal Transfer
                      </Typography.Text>
                      <div
                        style={{
                          display: "flex",
                          alignItems: "center",
                          gap: 8,
                          backgroundColor: token.colorSuccessBg,
                          padding: "6px 12px",
                          borderRadius: "9999px",
                          border: `1px solid ${token.colorPrimaryBorder}`,
                          flexShrink: 0,
                        }}
                      >
                        <div
                          style={{
                            width: 6,
                            height: 6,
                            backgroundColor: token.colorPrimary,
                            borderRadius: "50%",
                          }}
                        />
                        <Typography.Text strong style={{ fontSize: "0.75rem" }}>
                          {t("securedIdr")}
                        </Typography.Text>
                      </div>
                    </Row>

                    <Space
                      size={16}
                      style={{
                        marginBottom: 24,
                        position: "relative",
                        zIndex: 10,
                        display: "block",
                      }}
                    >
                      <Form.Item
                        name="amount"
                        label={
                          <label htmlFor="transfer-amount">
                            {t("nominalLabel")}
                          </label>
                        }
                        rules={[rule("amount")]}
                        validateTrigger="onBlur"
                        required
                      >
                        <Input
                          id="transfer-amount"
                          data-testid="amount-input"
                          value={formattedAmount}
                          onChange={handleAmountChange}
                          placeholder="0"
                          inputMode="numeric"
                          aria-required="true"
                          style={{
                            width: "100%",
                            fontSize: "2rem",
                            fontWeight: 600,
                          }}
                          prefix={<Typography.Text type="secondary" style={{ fontWeight: 600 }}>Rp</Typography.Text>}
                        />
                      </Form.Item>

                      <Form.Item
                        name="description"
                        label={
                          <label htmlFor="transfer-memo">
                            {t("noteLabel")}
                          </label>
                        }
                        rules={[rule("description")]}
                        validateTrigger="onBlur"
                      >
                        <Input
                          id="transfer-memo"
                          data-testid="description-input"
                          type="text"
                          placeholder="Apa tujuan transfer ini?"
                          style={{
                            width: "100%",
                            fontSize: "1rem",
                          }}
                        />
                      </Form.Item>
                    </Space>
                  </Card>

                  <div style={{ margin: "16px 0" }}>
                    <Checkbox
                      checked={saveRecipient}
                      onChange={(e) => setSaveRecipient(e.target.checked)}
                    >
                      {t("saveRecipientLabel")}
                    </Checkbox>
                  </div>

                  <Button
                    type="primary"
                    htmlType="button"
                    onClick={handleReview}
                    data-testid="review-transfer-button"
                    block
                    size="large"
                  >
                    {t("continueButton")}
                    <ArrowRight
                      style={{ width: 20, height: 20, marginLeft: 8 }}
                    />
                  </Button>
                </Form>
              </Space>
            </Col>

            <Col xs={24} lg={10}>
              <Space orientation="vertical" size={16} style={{ width: "100%" }}>
                <Card
                  title={
                    <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12 }}>
                      <Typography.Text strong style={{ fontSize: 18 }}>
                        {t("summaryTitle")}
                      </Typography.Text>
                      <FileText aria-hidden="true" style={{ width: 20, height: 20, color: token.colorTextTertiary }} />
                    </div>
                  }
                >
                  <div
                    style={{ display: "flex", flexDirection: "column", gap: 12 }}
                  >
                    <Row justify="space-between">
                      <Typography.Text type="secondary">
                        {t("summaryAmount")}
                      </Typography.Text>
                      <Typography.Text
                        strong
                        style={{ fontVariantNumeric: "tabular-nums" }}
                      >
                        {formatCurrency(amount)}
                      </Typography.Text>
                    </Row>
                    <Row justify="space-between">
                      <Typography.Text type="secondary">
                        {t("summaryFee")}
                      </Typography.Text>
                      <Typography.Text strong>
                        {selectedTransferType?.fee}
                      </Typography.Text>
                    </Row>
                    <Row justify="space-between">
                      <Typography.Text type="secondary">
                        {t("summaryTotal")}
                      </Typography.Text>
                      <Typography.Text
                        strong
                        style={{ fontVariantNumeric: "tabular-nums" }}
                      >
                        {formatCurrency(amount)}
                      </Typography.Text>
                    </Row>
                    <Row justify="space-between">
                      <Typography.Text type="secondary">
                        {t("summaryTime")}
                      </Typography.Text>
                      <Typography.Text strong>
                        {selectedTransferType?.processingTime}
                      </Typography.Text>
                    </Row>
                  </div>
                  <div
                    style={{
                      marginTop: 16,
                      display: "flex",
                      alignItems: "center",
                      gap: 8,
                      padding: "10px 12px",
                      borderRadius: 12,
                      backgroundColor: token.colorPrimaryBg,
                      color: token.colorPrimaryText,
                    }}
                  >
                    <ShieldCheck style={{ width: 16, height: 16, flex: "none" }} />
                    <Typography.Text style={{ fontSize: 12 }}>
                      {t("securedIdr")}
                    </Typography.Text>
                  </div>
                </Card>
                <Card id="transfer-saved-recipients">
                  <Row
                    justify="space-between"
                    align="middle"
                    style={{ marginBottom: 24 }}
                  >
                    <Typography.Text strong>
                      {t("savedRecipients")}
                    </Typography.Text>
                    <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                      {recentContacts.length}
                    </Typography.Text>
                  </Row>

                  <div style={{ display: "flex", flexDirection: "column", gap: 4 }}>
                    {recentContacts.map((c) => {
                      const isActive = selectedContact === c.accountId;
                      return (
                        <Button
                          key={c.accountId}
                          type="text"
                          htmlType="button"
                          onClick={() => handleContactSelect(c)}
                          data-testid={`favorite-contact-${c.name.toLowerCase()}`}
                          style={{
                            display: "flex",
                            alignItems: "center",
                            gap: 12,
                            height: "auto",
                            padding: "10px 8px",
                            borderRadius: 12,
                            textAlign: "left",
                            ...(isActive
                              ? { backgroundColor: token.colorPrimaryBg }
                              : {}),
                          }}
                        >
                          <span
                            aria-hidden="true"
                            style={{
                              width: 40,
                              height: 40,
                              flex: "none",
                              borderRadius: 12,
                              display: "flex",
                              alignItems: "center",
                              justifyContent: "center",
                              fontWeight: 600,
                              backgroundColor: token.colorPrimaryBg,
                              color: token.colorPrimaryText,
                            }}
                          >
                            {c.initial}
                          </span>
                          <span style={{ flex: 1, minWidth: 0 }}>
                            <Typography.Text
                              strong
                              style={{ display: "block", fontSize: 14 }}
                            >
                              {c.name}
                            </Typography.Text>
                            <Typography.Text
                              type="secondary"
                              style={{ fontSize: 12 }}
                            >
                              {c.accountId}
                            </Typography.Text>
                          </span>
                          <ChevronRight
                            aria-hidden="true"
                            style={{
                              width: 16,
                              height: 16,
                              color: token.colorTextTertiary,
                            }}
                          />
                        </Button>
                      );
                    })}
                    <Button
                      type="text"
                      htmlType="button"
                      onClick={openBeneficiaryModal}
                      aria-label="Tambah penerima"
                      data-testid="add-beneficiary-button"
                      style={{
                        display: "flex",
                        alignItems: "center",
                        gap: 12,
                        height: "auto",
                        padding: "10px 8px",
                        borderRadius: 12,
                        textAlign: "left",
                        border: `1px dashed ${token.colorBorderSecondary}`,
                      }}
                    >
                      <span
                        aria-hidden="true"
                        style={{
                          width: 40,
                          height: 40,
                          flex: "none",
                          borderRadius: 12,
                          display: "flex",
                          alignItems: "center",
                          justifyContent: "center",
                          backgroundColor: token.colorFillTertiary,
                          color: token.colorTextSecondary,
                        }}
                      >
                        <PlusCircle style={{ width: 20, height: 20 }} />
                      </span>
                      <Typography.Text type="secondary" strong>
                        Tambah
                      </Typography.Text>
                    </Button>
                  </div>

                  <div style={{ marginTop: "auto", paddingTop: 40 }}>
                    <div
                      style={{
                        background: token.colorText,
                        borderRadius: 24,
                        padding: 24,
                        position: "relative",
                        overflow: "hidden",
                      }}
                    >
                      <div style={{ position: "relative", zIndex: 10 }}>
                        <Typography.Title
                          level={3}
                          style={{
                            marginBottom: 8,
                            color: token.colorBgLayout, // inverse of the colorText panel in both themes
                          }}
                        >
                          Bantuan?
                        </Typography.Title>
                        <Typography.Text
                          style={{
                            display: "block",
                            marginBottom: 32,
                            lineHeight: 1.5,
                            color: token.colorBgLayout,
                          }}
                        >
                          Proteksi & panduan transaksi aman.
                        </Typography.Text>
                        <Button
                          type="primary"
                          htmlType="button"
                          onClick={() => router.push("/support")}
                          data-testid="contact-support-button"
                        >
                          Hubungi Kami
                        </Button>
                      </div>
                    </div>
                  </div>
                </Card>
              </Space>
            </Col>
          </Row>

        <Card
          title={t("recentTransfersTitle")}
          extra={
            <Link href="/transactions" style={{ fontSize: 13, fontWeight: 600 }}>
              {t("viewAll")}
            </Link>
          }
        >
          {(recentTransactions ?? []).length === 0 ? (
            <Typography.Text type="secondary">
              {t("emptyRecent")}
            </Typography.Text>
          ) : (
            (recentTransactions ?? []).slice(0, 4).map((tx) => {
              const label = tx.description || tx.type;
              const initials = label
                .split(/\s+/)
                .filter(Boolean)
                .slice(0, 2)
                .map((word) => word[0])
                .join("")
                .toUpperCase();
              return (
                <div
                  key={tx.id}
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: 12,
                    padding: "12px 0",
                    borderBottom: `1px solid ${token.colorBorderSecondary}`,
                  }}
                >
                  <span
                    aria-hidden="true"
                    style={{
                      width: 40,
                      height: 40,
                      flex: "none",
                      borderRadius: 9999,
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "center",
                      fontWeight: 600,
                      fontSize: 12,
                      backgroundColor: token.colorPrimaryBg,
                      color: token.colorPrimaryText,
                    }}
                  >
                    {initials}
                  </span>
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <Typography.Text strong style={{ display: "block", fontSize: 14 }}>
                      {label}
                    </Typography.Text>
                    <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                      {tx.type}
                    </Typography.Text>
                  </div>
                  <div style={{ textAlign: "right" }}>
                    <Typography.Text
                      strong
                      style={{ display: "block", fontVariantNumeric: "tabular-nums" }}
                    >
                      {formatCurrency(tx.amount)}
                    </Typography.Text>
                    <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                      {format(new Date(tx.createdAt), "d MMM, HH:mm", {
                        locale: id,
                      })}
                    </Typography.Text>
                  </div>
                </div>
              );
            })
          )}
        </Card>
        </Space>
        <Modal
          title="Tambah Penerima"
          open={showBeneficiaryModal}
          onOk={handleBeneficiarySubmit}
          onCancel={closeBeneficiaryModal}
          confirmLoading={createBeneficiary.isPending}
          okText="Simpan"
          cancelText="Batal"
          destroyOnHidden
        >
          <Space
            orientation="vertical"
            size={16}
            style={{ width: "100%", marginTop: 16 }}
          >
            <Space orientation="vertical" size={4} style={{ width: "100%" }}>
              <label
                htmlFor="new-beneficiary-name"
                style={{
                  fontSize: 12,
                  fontWeight: 600,
                  color: "var(--ant-color-text-secondary)",
                  textTransform: "uppercase",
                  letterSpacing: "0.1em",
                }}
              >
                Nama Penerima (opsional)
              </label>
              <Input
                id="new-beneficiary-name"
                data-testid="new-beneficiary-name"
                value={beneficiaryNickname}
                onChange={(e) => setBeneficiaryNickname(e.target.value)}
                placeholder="Nama panggilan"
                maxLength={100}
              />
            </Space>
            <Space orientation="vertical" size={4} style={{ width: "100%" }}>
              <label
                htmlFor="new-beneficiary-account"
                style={{
                  fontSize: 12,
                  fontWeight: 600,
                  color: "var(--ant-color-text-secondary)",
                  textTransform: "uppercase",
                  letterSpacing: "0.1em",
                }}
              >
                Nomor Rekening
              </label>
              <Input
                id="new-beneficiary-account"
                data-testid="new-beneficiary-account"
                value={beneficiaryAccountNumber}
                onChange={(e) =>
                  setBeneficiaryAccountNumber(e.target.value.replace(/\D/g, ""))
                }
                placeholder="1234567890"
                inputMode="numeric"
                maxLength={20}
              />
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                Bank: PAYU, 10-20 digit
              </Typography.Text>
            </Space>
          </Space>
        </Modal>
      </div>
    </DashboardLayout>
  );
}
