"use client";

import { useEffect } from "react";

import { useMutation } from "@tanstack/react-query";
import KYCService from "@/services/KYCService";
import {
  Button,
  Form,
  Input,
  Steps,
  Space,
  Row,
  Col,
  Typography,
  theme,
} from "antd";
import { registerUserSchema, type RegisterUserRequest } from "@/types";
import { zodFieldRule } from "@/lib/zodForm";
import api from "@/lib/api";
import { getFinancialMutationHeaders } from "@/lib/utils";
import { useRouter } from "@/lib/navigation";
import {
  Camera,
  ChevronRight,
  CheckCircle2,
  ArrowLeft,
  Loader2,
  Eye,
  EyeOff,
  AlertCircle,
} from "@/components/icons";
import { useState, useRef } from "react";
import { flushSync } from "react-dom";
import { Link } from "@/lib/navigation";
import { withViewTransition } from "@/lib/motion";

import Image from "next/image";
import { useTranslations } from "next-intl";
import { notify as toast } from "@/lib/notify";
import { SkipLink } from "@/lib/a11y";

const { Title, Text } = Typography;

// Branding panel is always dark (same surface as login-form.tsx), so it uses the
// DESIGN.md surface tokens rather than light-mode antd tokens. The foreground
// colours are explicit because the antd text tokens are tuned for a light
// surface — on this panel they would be unreadable.
import { BRAND_PANEL_BG as BRAND_BG, BRAND_PANEL_FG as BRAND_FG, LIME_ACCENT } from "@/theme/tokens";

export default function OnboardingForm() {
  const t = useTranslations("auth.onboarding");
  const tAuth = useTranslations("auth");
  const router = useRouter();
  const { token } = theme.useToken();
  const [step, setStep] = useState(1);
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [ktpFile, setKtpFile] = useState<File | null>(null);
  const [ktpPreview, setKtpPreview] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (!ktpPreview) return;
    return () => URL.revokeObjectURL(ktpPreview);
  }, [ktpPreview]);
  const goToStep = (next: number) => {
    withViewTransition(() => flushSync(() => setStep(next)));
  };
  // Stable per-mount external ID — computed once via useState lazy initializer
  // (acceptable to the React 19 linter, unlike Date.now() in useRef or useMemo).
  const [stableExternalId] = useState(() => {
    const rnd =
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID().substring(0, 8)
        : Math.random().toString(36).substring(2, 10);
    return `KTP-${Date.now()}-${rnd}`;
  });

  const fileToBase64 = (file: File) =>
    new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => {
        const result = reader.result as string;
        resolve(result.includes(",") ? result.split(",")[1] : result);
      };
      reader.onerror = () => reject(new Error("Failed to read file"));
      reader.readAsDataURL(file);
    });

  const [form] = Form.useForm<RegisterUserRequest>();
  const rule = (field: string) => zodFieldRule(form, registerUserSchema, field);
  const onValid = (values: RegisterUserRequest) => {
    mutation.mutate(
      registerUserSchema.parse({
        ...values,
        externalId: values.externalId || stableExternalId,
      }),
    );
  };

  const mutation = useMutation({
    mutationFn: async (data: RegisterUserRequest) => {
      const { confirmPassword: _confirmPassword, ...payload } =
        data as RegisterUserRequest & { confirmPassword?: string };
      const res = await api.post("/accounts/register", payload, {
        headers: getFinancialMutationHeaders(),
      });
      // ponytail: upload KTP to kyc-service if present — Flow #28 minimal, non-blocking KYC
      if (ktpFile) {
        try {
          const base64 = await fileToBase64(ktpFile);
          const userId =
            (res.data as unknown as { data?: { id?: string }; id?: string })
              ?.data?.id ||
            (res.data as unknown as { id?: string })?.id ||
            payload.username;
          const start = await KYCService.startVerification({
            userId: String(userId),
            fullName: payload.fullName,
            nik: payload.nik,
            dateOfBirth: "1990-01-01",
            address: "Indonesia",
            phone: (payload as unknown as { phoneNumber?: string }).phoneNumber,
          });
          await KYCService.uploadKtp({
            verificationId: start.verificationId,
            ktpImage: base64,
            nik: payload.nik,
          });
        } catch (kycErr) {
          console.warn("KYC upload failed (non-blocking):", kycErr);
        }
      }
      return res;
    },
    onSuccess: () => {
      withViewTransition(() => flushSync(() => setStep(3)));
      setTimeout(() => router.push("/login"), 2500);
    },
    onError: (error) => {
      console.error(
        "Registration failed:",
        error instanceof Error ? error.message : "Unknown error",
      );
      toast.error(t("registrationFailed"));
    },
  });

  useEffect(() => {
    const stepTitles = [
      t("steps.identity"),
      t("steps.profile"),
      t("steps.complete"),
    ];
    document.title = `${stepTitles[step - 1]} | PayU Digital Banking`;
    document.documentElement.dataset.hydrated = "onboarding";
  }, [step, t]);

  const labelStyle: React.CSSProperties = {
    fontSize: token.fontSize,
    fontWeight: 600,
  };
  const iconTile = (size: number): React.CSSProperties => ({
    width: size,
    height: size,
    borderRadius: "50%",
    background: token.colorPrimaryBg,
    color: token.colorPrimaryText,
    display: "flex",
    alignItems: "center",
    justifyContent: "center",
  });

  return (
    <>
      <SkipLink />
      <main
        id="main-content"
        style={{
          minHeight: "100dvh",
          display: "flex",
          background: "var(--ant-color-bg-container)",
        }}
      >
        <Row
          style={{
            width: "100%",
            minHeight: "100dvh",
            flexWrap: "nowrap",
            alignItems: "stretch",
          }}
        >
      {/* Left Panel - Branding (hidden on mobile) */}
      <Col
        className="payu-lg-only"
        xs={0}
        lg={12}
        style={{
          // No inline `display`: .payu-lg-only owns it (none below lg, flex above).
          flex: "1.05 1 0%",
          flexDirection: "column",
          justifyContent: "space-between",
          gap: 48,
          padding: "clamp(2rem, 4vw, 3.5rem)",
          background: BRAND_BG,
          color: BRAND_FG,
          position: "relative",
          overflow: "hidden",
        }}
        aria-label={t("brandingLabel")}
      >
        <div
          style={{
            position: "absolute",
            top: "-20%",
            right: "-20%",
            width: 620,
            height: 620,
            borderRadius: 9999,
            background: `radial-gradient(circle at 40% 40%, color-mix(in srgb, ${LIME_ACCENT} 45%, transparent), transparent 62%)`,
          }}
          aria-hidden="true"
        />
        <div
          style={{
            position: "absolute",
            bottom: "-35%",
            left: "-25%",
            width: 560,
            height: 560,
            borderRadius: 9999,
            border: `1px solid color-mix(in srgb, ${LIME_ACCENT} 30%, transparent)`,
          }}
          aria-hidden="true"
        />

        <div style={{ position: "relative", zIndex: 1 }}>
          <Link
            href="/"
            className="payu-focus-ring"
            style={{
              display: "inline-flex",
              alignItems: "center",
              gap: 12,
              color: BRAND_FG,
            }}
            aria-label="PayU"
          >
            <span
              style={{
                width: 44,
                height: 44,
                borderRadius: 12,
                background: LIME_ACCENT,
                color: BRAND_BG,
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
              }}
              aria-hidden="true"
            >
              <svg viewBox="0 0 24 24" fill="none" style={{ width: 24, height: 24 }}>
                <path
                  d="M5.5 6v6a6.5 6.5 0 0 0 13 0V6"
                  stroke="currentColor"
                  strokeWidth={2.6}
                  strokeLinecap="round"
                />
                <path
                  d="M12 2.5c2.6.7 4.3 2.3 4.8 4.7-2.4.4-4.1-.9-4.8-4.7Z"
                  fill="currentColor"
                  opacity={0.85}
                />
              </svg>
            </span>
            <span
              style={{
                display: "flex",
                flexDirection: "column",
                lineHeight: 1.2,
              }}
            >
              <span
                style={{
                  fontSize: 24,
                  fontWeight: 700,
                  letterSpacing: "-0.04em",
                }}
              >
                PayU
              </span>
              <span
                style={{
                  fontSize: 12,
                  fontWeight: 500,
                  color: `color-mix(in srgb, ${BRAND_FG} 70%, transparent)`,
                }}
              >
                {tAuth("brandTagline")}
              </span>
            </span>
          </Link>
        </div>

        <div style={{ position: "relative", zIndex: 1, maxWidth: "30ch" }}>
          <Title
            level={2}
            style={{
              fontSize: "clamp(1.9rem, 3.4vw, 3rem)",
              lineHeight: 1.02,
              letterSpacing: "-0.04em",
              margin: 0,
              color: BRAND_FG,
            }}
          >
            {t("branding.quote")}
          </Title>
          <Text
            style={{
              display: "block",
              marginTop: 16,
              maxWidth: "42ch",
              fontSize: 18,
              lineHeight: 1.6,
              color: `color-mix(in srgb, ${BRAND_FG} 75%, transparent)`,
            }}
          >
            {t("branding.desc")}
          </Text>
          <Space orientation="vertical" size={12} style={{ marginTop: 32 }}>
            {[
              t("branding.features.endToEnd"),
              t("branding.features.noAdminFee"),
              t("branding.features.ojk"),
            ].map((feature) => (
              <div
                key={feature}
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 10,
                  fontSize: 13,
                  color: `color-mix(in srgb, ${BRAND_FG} 86%, transparent)`,
                }}
              >
                <span
                  style={{
                    width: 22,
                    height: 22,
                    borderRadius: 9999,
                    background: `color-mix(in srgb, ${LIME_ACCENT} 18%, transparent)`,
                    color: LIME_ACCENT,
                    display: "grid",
                    placeItems: "center",
                    flexShrink: 0,
                  }}
                  aria-hidden="true"
                >
                  <CheckCircle2 style={{ width: 13, height: 13 }} />
                </span>
                <span style={{ fontWeight: 500 }}>{feature}</span>
              </div>
            ))}
          </Space>
        </div>
      </Col>

      {/* Right Panel - Form Flow */}
      <Col
        xs={24}
        lg={12}
        style={{
          display: "flex",
          flex: "1 1 0%",
          flexDirection: "column",
          alignItems: "center",
          justifyContent: "center",
          padding: "clamp(1.5rem, 4vw, 4rem)",
          background: "var(--ant-color-bg-container)",
        }}
        aria-labelledby="onboarding-title"
      >
        <div style={{ width: "100%", maxWidth: 420 }}>
          {/* Mobile brand lockup (hidden at lg): the brand panel carries the
              wordmark on desktop; below lg this row keeps the same identity
              and home link on the light surface. */}
          <Row>
            <Col xs={24} lg={0} style={{ marginBottom: 24 }}>
              <Link
                href="/"
                className="payu-focus-ring"
                aria-label="PayU"
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  minHeight: 44,
                  gap: 12,
                  color: token.colorText,
                  textDecoration: "none",
                }}
              >
                <span
                  style={{
                    width: 44,
                    height: 44,
                    borderRadius: 12,
                    background: LIME_ACCENT,
                    color: BRAND_BG,
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                    flexShrink: 0,
                  }}
                  aria-hidden="true"
                >
                  <svg viewBox="0 0 24 24" fill="none" style={{ width: 24, height: 24 }}>
                    <path
                      d="M5.5 6v6a6.5 6.5 0 0 0 13 0V6"
                      stroke="currentColor"
                      strokeWidth={2.6}
                      strokeLinecap="round"
                    />
                    <path
                      d="M12 2.5c2.6.7 4.3 2.3 4.8 4.7-2.4.4-4.1-.9-4.8-4.7Z"
                      fill="currentColor"
                      opacity={0.85}
                    />
                    </svg>
                  </span>
                  <span style={{ display: "flex", flexDirection: "column", lineHeight: 1.2 }}>
                    <span style={{ fontSize: 24, fontWeight: 700, letterSpacing: "-0.04em" }}>
                      PayU
                    </span>
                    <span
                      style={{
                        fontSize: 12,
                        fontWeight: 500,
                        color: token.colorTextDescription,
                      }}
                    >
                      {tAuth("brandTagline")}
                    </span>
                  </span>
              </Link>
            </Col>
          </Row>

          {/* Mobile back link (hidden at lg) */}
          <Row>
            <Col xs={24} lg={0} style={{ marginBottom: 16 }}>
              <Link
                href="/login"
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  gap: 8,
                  fontSize: token.fontSize,
                  color: token.colorTextSecondary,
                }}
              >
                <ArrowLeft style={{ width: 16, height: 16 }} />
                <span>{t("back")}</span>
              </Link>
            </Col>
          </Row>

          {/* Progress Steps */}
          <nav style={{ marginBottom: 24 }} aria-label={t("progressLabel")}>
            <Steps
              current={step - 1}
              items={[
                {
                  title: t("steps.identity"),
                  content: t("steps.identitySub"),
                },
                {
                  title: t("steps.profile"),
                  content: t("steps.profileSub"),
                },
                {
                  title: t("steps.complete"),
                  content: t("steps.completeSub"),
                },
              ]}
            />
          </nav>

          <Space
            orientation="vertical"
            size={8}
            style={{ marginBottom: 24, width: "100%" }}
          >
            <Title
              level={1}
              style={{
                margin: 0,
                fontSize: 32,
                letterSpacing: "-0.025em",
              }}
            >
              {t("openAccount")}
            </Title>
            <Text type="secondary" style={{ fontSize: 16 }}>
              {t("openAccountLead")}
            </Text>
          </Space>

          {step === 1 && (
            <Space
              orientation="vertical"
              size={24}
              style={{ width: "100%", viewTransitionName: "onboarding-step" }}
            >
              <div
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 12,
                  padding: "12px 16px",
                  borderRadius: 16,
                  background: token.colorInfoBg,
                  color: token.colorText,
                  fontSize: token.fontSize,
                }}
              >
                <AlertCircle
                  style={{ width: 20, height: 20, flexShrink: 0 }}
                  aria-hidden="true"
                />
                <span>{t("step1.banner")}</span>
              </div>
              <div style={{ textAlign: "center" }}>
                <Space orientation="vertical" size={8}>
                  <Title id="onboarding-title" level={3} style={{ margin: 0 }}>
                    {t("step1.title")}
                  </Title>
                  <Text type="secondary">{t("step1.subtitle")}</Text>
                </Space>
              </div>

              <input
                type="file"
                accept="image/*"
                ref={fileInputRef}
                style={{ display: "none" }}
                aria-label="Unggah file"
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (file) {
                    setKtpFile(file);
                    setKtpPreview(URL.createObjectURL(file));
                  }
                }}
              />

              <div
                style={{
                  border: `2px dashed ${ktpFile ? token.colorBorder : token.colorErrorBorder}`,
                  borderRadius: 24,
                  padding: 32,
                  cursor: "pointer",
                  display: "flex",
                  flexDirection: "column",
                  alignItems: "center",
                  justifyContent: "center",
                  textAlign: "center",
                  gap: 16,
                  background: ktpFile
                    ? token.colorFillQuaternary
                    : token.colorErrorBg,
                }}
                tabIndex={0}
                role="button"
                className="payu-focus-ring"
                aria-label={t("step1.clickToUpload")}
                onClick={() => fileInputRef.current?.click()}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === " ") {
                    e.preventDefault();
                    fileInputRef.current?.click();
                  }
                }}
              >
                <div style={iconTile(64)}>
                  <Camera
                    style={{ width: 32, height: 32 }}
                    aria-hidden="true"
                  />
                </div>
                {ktpPreview && (
                  <div
                    style={{
                      position: "relative",
                      width: "100%",
                      maxWidth: 360,
                      aspectRatio: "1.586 / 1",
                      borderRadius: 16,
                      overflow: "hidden",
                      border: `1px solid ${token.colorBorder}`,
                      background: token.colorBgContainer,
                    }}
                  >
                    <Image
                      src={ktpPreview}
                      alt=""
                      width={360}
                      height={227}
                      unoptimized
                      style={{ width: "100%", height: "100%", objectFit: "cover", display: "block" }}
                    />
                    <span className="payu-id-scan" aria-hidden="true" />
                    <span className="payu-id-corner payu-id-corner--tl" aria-hidden="true" />
                    <span className="payu-id-corner payu-id-corner--tr" aria-hidden="true" />
                    <span className="payu-id-corner payu-id-corner--bl" aria-hidden="true" />
                    <span className="payu-id-corner payu-id-corner--br" aria-hidden="true" />
                  </div>
                )}
                <Space orientation="vertical" size={4}>
                  <Text strong>{t("step1.clickToUpload")}</Text>
                  <Text type="secondary" style={{ fontSize: token.fontSizeSM }}>
                    {t("step1.formats")}
                  </Text>
                  {ktpFile && (
                    <Text
                      style={{
                        fontSize: token.fontSizeSM,
                        color: token.colorPrimaryText,
                        fontWeight: 500,
                      }}
                    >
                      {ktpFile.name}
                    </Text>
                  )}
                </Space>
              </div>

              <Button
                type="primary"
                block
                size="large"
                onClick={() => goToStep(2)}
                disabled={!ktpFile}
              >
                {t("step1.button")}{" "}
                <ChevronRight
                  style={{ marginLeft: 8, width: 16, height: 16 }}
                />
              </Button>
              {!ktpFile && (
                <Text
                  type="secondary"
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: 8,
                    fontWeight: 500,
                  }}
                >
                  <AlertCircle
                    style={{ width: 16, height: 16, flexShrink: 0 }}
                  />
                  <span>{t("step1.uploadRequiredHint")}</span>
                </Text>
              )}
            </Space>
          )}

          {step === 2 && (
            <Space
              orientation="vertical"
              size={32}
              style={{ width: "100%", viewTransitionName: "onboarding-step" }}
            >
              <div style={{ textAlign: "center" }}>
                <Space orientation="vertical" size={8}>
                  <Title id="onboarding-title" level={3} style={{ margin: 0 }}>
                    {t("step2.title")}
                  </Title>
                  <Text type="secondary">{t("step2.subtitle")}</Text>
                </Space>
              </div>

              <Form
                form={form}
                onFinish={onValid}
                layout="vertical"
                initialValues={{ externalId: stableExternalId }}
              >
                <Row gutter={[20, 0]}>
                  <Col span={24}>
                    <Form.Item
                      name="nik"
                      rules={[rule("nik")]}
                      label={
                        <label htmlFor="onboarding-nik" style={labelStyle}>
                          {t("step2.nik")}
                        </label>
                      }
                    >
                      <Input
                        id="onboarding-nik"
                        placeholder={t("step2.nikPlaceholder")}
                        maxLength={16}
                        inputMode="numeric"
                        onKeyPress={(e) => {
                          if (!/[0-9]/.test(e.key)) {
                            e.preventDefault();
                          }
                        }}
                      />
                    </Form.Item>
                  </Col>
                  <Col span={24}>
                    <Form.Item
                      name="fullName"
                      rules={[rule("fullName")]}
                      label={
                        <label htmlFor="onboarding-fullname" style={labelStyle}>
                          {t("step2.fullName")}
                        </label>
                      }
                    >
                      <Input
                        id="onboarding-fullname"
                        autoComplete="name"
                        placeholder={t("step2.fullNamePlaceholder")}
                      />
                    </Form.Item>
                  </Col>
                  <Col xs={24} md={12}>
                    <Form.Item
                      name="email"
                      rules={[rule("email")]}
                      label={
                        <label htmlFor="onboarding-email" style={labelStyle}>
                          {t("step2.email")}
                        </label>
                      }
                    >
                      <Input
                        id="onboarding-email"
                        type="email"
                        autoComplete="email"
                        placeholder={t("step2.emailPlaceholder")}
                      />
                    </Form.Item>
                  </Col>
                  <Col xs={24} md={12}>
                    <Form.Item
                      name="username"
                      rules={[rule("username")]}
                      label={
                        <label htmlFor="onboarding-username" style={labelStyle}>
                          {t("step2.username")}
                        </label>
                      }
                    >
                      <Input
                        id="onboarding-username"
                        autoComplete="username"
                        placeholder={t("step2.usernamePlaceholder")}
                      />
                    </Form.Item>
                  </Col>
                  <Col xs={24} md={12}>
                    <Form.Item
                      name="password"
                      rules={[rule("password")]}
                      label={
                        <label htmlFor="onboarding-password" style={labelStyle}>
                          {t("step2.password")}
                        </label>
                      }
                    >
                      <Input
                        id="onboarding-password"
                        type={showPassword ? "text" : "password"}
                        placeholder={t("step2.passwordPlaceholder")}
                        autoComplete="new-password"
                        suffix={
                          <Button
                            type="text"
                            shape="circle"
                            icon={
                              showPassword ? (
                                <EyeOff style={{ width: 20, height: 20 }} aria-hidden="true" />
                              ) : (
                                <Eye style={{ width: 20, height: 20 }} aria-hidden="true" />
                              )
                            }
                            onClick={() => setShowPassword(!showPassword)}
                            aria-label={
                              showPassword
                                ? t("step2.hidePassword")
                                : t("step2.showPassword")
                            }
                          />
                        }
                      />
                    </Form.Item>
                  </Col>
                  <Col xs={24} md={12}>
                    <Form.Item
                      name="confirmPassword"
                      rules={[rule("confirmPassword")]}
                      dependencies={["password"]}
                      label={
                        <label
                          htmlFor="onboarding-confirm-password"
                          style={labelStyle}
                        >
                          {t("step2.confirmPassword")}
                        </label>
                      }
                    >
                      <Input
                        id="onboarding-confirm-password"
                        type={showConfirmPassword ? "text" : "password"}
                        placeholder={t("step2.confirmPasswordPlaceholder")}
                        autoComplete="new-password"
                        suffix={
                          <Button
                            type="text"
                            shape="circle"
                            icon={
                              showConfirmPassword ? (
                                <EyeOff style={{ width: 20, height: 20 }} aria-hidden="true" />
                              ) : (
                                <Eye style={{ width: 20, height: 20 }} aria-hidden="true" />
                              )
                            }
                            onClick={() =>
                              setShowConfirmPassword(!showConfirmPassword)
                            }
                            aria-label={
                              showConfirmPassword
                                ? t("step2.hidePassword")
                                : t("step2.showPassword")
                            }
                          />
                        }
                      />
                    </Form.Item>
                  </Col>
                </Row>
                <Form.Item
                  name="externalId"
                  hidden
                >
                  <Input type="hidden" />
                </Form.Item>
                <Space size={16} style={{ paddingTop: 24, width: "100%" }}>
                  <Button
                    type="default"
                    htmlType="button"
                    size="large"
                    onClick={() => goToStep(1)}
                  >
                    {t("step2.backButton")}
                  </Button>
                  <Button
                    type="primary"
                    htmlType="submit"
                    size="large"
                    style={{ flex: 1 }}
                    disabled={mutation.isPending}
                  >
                    {mutation.isPending ? (
                      <Loader2 className="animate-spin" />
                    ) : (
                      t("step2.submitButton")
                    )}
                  </Button>
                </Space>
              </Form>
            </Space>
          )}

          {step === 3 && (
            <Space
              orientation="vertical"
              size={16}
              style={{
                width: "100%",
                textAlign: "center",
                padding: "40px 0",
                viewTransitionName: "onboarding-step",
              }}
            >
              {/* F-08: the step change is the outcome — announce it. */}
              <span role="status" aria-live="polite" className="sr-only">
                {t("step3.title")}
              </span>
              <div
                className="animate-seal-lock"
                style={{ ...iconTile(96), margin: "0 auto" }}
              >
                <CheckCircle2 style={{ width: 48, height: 48 }} />
              </div>
              <Space orientation="vertical" size={8}>
                <Title id="onboarding-title" level={2} style={{ margin: 0 }}>
                  {t("step3.title")}
                </Title>
                <Text
                  type="secondary"
                  style={{ maxWidth: 320, margin: "0 auto", display: "block" }}
                >
                  {t("step3.subtitle")}
                </Text>
              </Space>
              <Loader2
                className="animate-spin"
                style={{
                  width: 24,
                  height: 24,
                  color: token.colorPrimaryText,
                  margin: "16px auto 0",
                }}
                aria-label={t("processing")}
              />
              <Link
                href="/login"
                className="payu-focus-ring"
                style={{ fontWeight: 600 }}
              >
                {t("signIn")}
              </Link>
            </Space>
          )}
          <p style={{ textAlign: "center", marginTop: 24, fontSize: 14 }}>
            <Text type="secondary">{t("haveAccount")}</Text>{" "}
            <Link href="/login" style={{ fontWeight: 600 }}>
              {t("signIn")}
            </Link>
          </p>
        </div>
      </Col>
    </Row>
      </main>
    </>
  );
}
