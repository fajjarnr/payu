"use client";

import { useSearchParams } from "next/navigation";
import { Link } from "@/lib/navigation";
import { flushSync } from "react-dom";
import { Button, Space, Typography, theme } from "antd";
import { ArrowRight, Loader2 } from "@/components/icons";
import { useTranslations } from "next-intl";
import { Suspense, useEffect, useState } from "react";
import { SkipLink } from "@/lib/a11y";
import { LoadingState } from "@/components/LoadingState";
import AuthShell from "@/components/auth/AuthShell";

const { Title, Text } = Typography;

/**
 * Page wrapper — provides Suspense boundary required by useSearchParams().
 * Next.js 16 bails out of static rendering when useSearchParams() is used
 * outside a Suspense boundary.
 */
export default function LoginPage() {
  return (
    <Suspense fallback={<LoginSkeleton />}>
      <LoginForm />
    </Suspense>
  );
}

function LoginSkeleton() {
  return (
    <>
      <SkipLink />
      <main id="main-content" style={{ minHeight: "100vh", background: "var(--ant-color-bg-layout)", display: "flex", alignItems: "center", justifyContent: "center" }}>
        <LoadingState variant="spinner" />
      </main>
    </>
  );
}

/**
 * LOGIN-003: the browser is redirected to Keycloak's own login page through
 * the BFF OIDC authorize endpoint (authorization-code + PKCE). Credentials
 * never touch the web-app or auth-service — Keycloak authenticates the user.
 */
function LoginForm() {
  const { token } = theme.useToken();
  const t = useTranslations("auth");
  const searchParams = useSearchParams();
  const error = searchParams.get("error");
  const [redirecting, setRedirecting] = useState(false);

  useEffect(() => {
    document.title = `${t("loginButton")} | PayU Digital Banking`;
    document.documentElement.dataset.hydrated = "login";
  }, [t]);

  return (
    <AuthShell
      title={t("loginBrandQuote")}
      description={t("loginBrandDesc")}
      tagline={t("brandTagline")}
      features={[t("features.endToEnd"), t("features.noAdminFee"), t("features.ojk")]}
    >
      <Space orientation="vertical" size={28} style={{ width: "100%" }}>
        <Space orientation="vertical" size={8} style={{ width: "100%" }}>
          <Title
            level={1}
            style={{
              fontSize: 32,
              fontWeight: 600,
              letterSpacing: "-0.025em",
              margin: 0,
            }}
          >
            {t("welcomeBack")}
          </Title>
          <Text type="secondary" style={{ fontSize: 16 }}>
            {t("subtitle")}
          </Text>
        </Space>

        {error && (
          <div
            className="animate-receipt-unfold"
            style={{
              borderRadius: 12,
              border: `1px solid ${token.colorErrorBorder}`,
              background: token.colorErrorBg,
              padding: "12px 16px",
              fontSize: 14,
              fontWeight: 500,
              color: token.colorErrorText,
            }}
            role="alert"
            data-testid="login-error"
          >
            {t("loginFailed")}
          </div>
        )}

        <Space orientation="vertical" size={16} style={{ width: "100%" }}>
          <Button
            type="primary"
            htmlType="button"
            data-testid="login-submit-button"
            disabled={redirecting}
            aria-busy={redirecting || undefined}
            style={{
              width: "100%",
              height: 48,
              fontWeight: 600,
              fontSize: 16,
            }}
            onClick={() => {
              flushSync(() => setRedirecting(true));
              window.location.assign(new URL("/api/auth/authorize", window.location.origin).toString());
            }}
          >
            {redirecting ? t("loggingIn") : t("loginButton")}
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
          <div style={{ display: "flex", justifyContent: "flex-end" }}>
            <Link
              href="/forgot-password"
              className="payu-focus-ring"
              style={{ fontSize: 14, fontWeight: 600, display: "inline-flex", alignItems: "center", minHeight: 44 }}
            >
              {t("forgotPassword")}
            </Link>
          </div>
          <Text type="secondary" style={{ fontSize: 12, textAlign: "center" }}>
            {t("oidcNote")}
          </Text>
        </Space>

        <div style={{ textAlign: "center", fontSize: 14 }}>
          <Text type="secondary">{t("noAccount")}</Text>{" "}
          <Link
            href="/onboarding"
            className="payu-focus-ring"
            data-testid="register-link"
            style={{
              fontWeight: 600,
              color: token.colorText,
              textDecoration: "underline",
              textUnderlineOffset: 3,
              display: "inline-flex",
              alignItems: "center",
              paddingBlock: 12,
              marginBlock: -12,
            }}
          >
            {t("registerLink")}{" "}
            <ArrowRight
              aria-hidden="true"
              style={{ width: 12, height: 12, marginLeft: 4 }}
            />
          </Link>
        </div>
      </Space>
    </AuthShell>
  );
}
