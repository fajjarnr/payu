"use client";

import { useState } from "react";
import { flushSync } from "react-dom";
import { useTranslations } from "next-intl";
import { Link } from "@/lib/navigation";
import { withViewTransition } from "@/lib/motion";
import { Button, Input, Space, Steps, Typography } from "antd";
import { ArrowLeft, ArrowRight, Loader2 } from "@/components/icons";
import { notify as toast } from "@/lib/notify";
import AuthShell from "@/components/auth/AuthShell";
import { useRuntimeOidcIssuer } from "@/hooks/useRuntimeOidcIssuer";

const { Title, Text } = Typography;

export default function ForgotPasswordPage() {
  const t = useTranslations("auth");
  const [email, setEmail] = useState("");
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [configError, setConfigError] = useState<string | null>(null);
  const [redirecting, setRedirecting] = useState(false);
  const oidcIssuer = useRuntimeOidcIssuer();

  // Password reset lives in the identity provider; the BFF has no
  // /api/auth/forgot-password route. Keycloak's own reset-credentials screen
  // (the target of its "Forgot Password?" link) is the real flow, and it works
  // because resetPasswordAllowed=true on the realm.
  const validate = (value: string) => {
    if (!value.trim()) return t("emailRequired");
    return null;
  };

  const handleSubmit = (e?: React.FormEvent) => {
    e?.preventDefault();
    const err = validate(email);
    withViewTransition(() =>
      flushSync(() => {
        setFieldError(err);
        setConfigError(null);
      }),
    );
    if (err) return;
    // Runtime issuer (deployment OIDC_ISSUER via public config) with
    // NEXT_PUBLIC_OIDC_ISSUER override; missing config = error, not redirect.
    const issuer = oidcIssuer;
    if (!issuer) {
      const msg = t("issuerMissing");
      withViewTransition(() => flushSync(() => setConfigError(msg)));
      toast.error(msg);
      return;
    }
    flushSync(() => setRedirecting(true));
    window.location.assign(issuer.replace(/\/$/, "") + "/login-actions/reset-credentials");
  };

  return (
    <AuthShell
      title={t("resetBrandTitle")}
      description={t("resetSubtitle")}
      tagline={t("brandTagline")}
      features={[t("features.endToEnd"), t("features.noAdminFee"), t("features.ojk")]}
    >
      <Space orientation="vertical" size={24} style={{ width: "100%" }}>
        <div style={{ viewTransitionName: "reset-steps" }}>
          <Steps
            orientation="vertical"
            size="small"
            current={0}
            items={[
              {
                title: t("forgotSteps.email"),
                content: t("forgotSteps.emailSub"),
              },
              {
                title: t("forgotSteps.code"),
                content: t("forgotSteps.codeSub"),
              },
              {
                title: t("forgotSteps.password"),
                content: t("forgotSteps.passwordSub"),
              },
            ]}
          />
        </div>
        <Space orientation="vertical" size={8} style={{ width: "100%" }}>
          <Title level={1} style={{ margin: 0, fontSize: 24 }}>
            {t("forgotTitle")}
          </Title>
          <Text type="secondary">{t("forgotLead")}</Text>
        </Space>
        <form onSubmit={handleSubmit} noValidate style={{ width: "100%" }}>
          <Space orientation="vertical" size={16} style={{ width: "100%" }}>
            <Space orientation="vertical" size={8} style={{ width: "100%" }}>
              <label htmlFor="email" style={{ fontSize: 14, fontWeight: 500 }}>
                {t("emailRegistered")}
              </label>
              <Input
                id="email"
                autoComplete="email"
                type="email"
                placeholder="fajar@payu.id"
                value={email}
                onChange={(e) => {
                  setEmail(e.target.value);
                  if (fieldError) setFieldError(null);
                }}
                onBlur={() => setFieldError(validate(email))}
                size="large"
                status={fieldError ? "error" : undefined}
                aria-invalid={fieldError ? true : undefined}
                aria-describedby={fieldError ? "email-error" : undefined}
              />
              {fieldError && (
                <Text
                  id="email-error"
                  type="danger"
                  role="alert"
                  className="animate-receipt-unfold"
                  style={{ fontSize: 12 }}
                >
                  {fieldError}
                </Text>
              )}
            </Space>
            <Button
              type="primary"
              htmlType="submit"
              size="large"
              block
              disabled={redirecting}
              aria-busy={redirecting || undefined}
              style={{ height: 48, fontWeight: 600 }}
            >
              {t("sendCode")}
              {redirecting ? (
                <Loader2
                  aria-hidden="true"
                  className="animate-spin"
                  style={{ width: 16, height: 16, marginLeft: 8 }}
                />
              ) : (
                <ArrowRight
                  aria-hidden="true"
                  style={{ width: 16, height: 16, marginLeft: 8 }}
                />
              )}
            </Button>
            {configError && (
              <Text
                type="danger"
                role="alert"
                className="animate-receipt-unfold"
                style={{ fontSize: 12 }}
              >
                {configError}
              </Text>
            )}
          </Space>
        </form>
        <Link
          href="/login"
          className="payu-focus-ring"
          style={{
            display: "inline-flex",
            alignItems: "center",
            minHeight: 44,
            gap: 8,
            fontSize: 14,
            fontWeight: 600,
          }}
        >
          <ArrowLeft aria-hidden="true" style={{ width: 16, height: 16 }} />
          {t("backToLogin")}
        </Link>
      </Space>
    </AuthShell>
  );
}
