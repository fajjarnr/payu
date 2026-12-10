"use client";

import type { ReactNode } from "react";
import Image from "next/image";
import { Link } from "@/lib/navigation";
import { Col, Row, Space, Typography, theme } from "antd";
import { CheckCircle2, ShieldCheck } from "@/components/icons";
import { useTranslations } from "next-intl";
import { BRAND_PANEL_BG, BRAND_PANEL_FG, LIME_ACCENT } from "@/theme/tokens";
import { SkipLink } from "@/lib/a11y";
const { Title, Text } = Typography;

export interface AuthShellProps {
  /** Brand-panel headline (per-screen copy). */
  title: string;
  /** Brand-panel supporting text. */
  description: string;
  /** Small line under the PayU wordmark. */
  tagline?: string;
  /** Brand-panel feature ticks; defaults to the shared auth copy. */
  features?: string[];
  /** Right-panel content: the screen's form. */
  children: ReactNode;
}

/**
 * Shared auth frame (login / forgot password / onboarding family): a centered
 * card on the sage canvas with an emerald brand column and a white form
 * column, matching the FigCraft UI design. The brand column is hidden below
 * `lg`; the form column is always full width there.
 */
export default function AuthShell({
  title,
  description,
  tagline,
  features,
  children,
}: AuthShellProps) {
  const t = useTranslations("auth");
  const { token } = theme.useToken();

  return (
    <>
      <SkipLink />
      <main
        id="main-content"
        style={{
          minHeight: "100vh",
          background: "var(--ant-color-bg-layout)",
          display: "flex",
          alignItems: "center",
          justifyContent: "center",
          padding: 24,
        }}
      >
        <Row
          style={{
            width: "100%",
            maxWidth: 1180,
            minHeight: 680,
            borderRadius: 24,
            overflow: "hidden",
            background: "var(--ant-color-bg-container)",
            boxShadow: "0 34px 80px -34px rgba(4, 46, 24, 0.38)",
          }}
        >
          {/* Left Panel - Branding (Hidden on mobile) */}
          <Col
            className="payu-lg-only"
            xs={0}
            lg={12}
            style={{
              // Always emerald in both themes: fixed brand surface, not a theme role.
              background: BRAND_PANEL_BG,
              borderRight: `1px solid color-mix(in srgb, ${token.colorTextLightSolid} 10%, transparent)`,
              padding: "48px 40px",
              // No inline `display`: .payu-lg-only owns it (none below lg, flex above).
              flexDirection: "column",
              justifyContent: "space-between",
              gap: 32,
              position: "relative",
              overflow: "hidden",
              color: BRAND_PANEL_FG,
            }}
          >
            {/* Background Effects */}
            <div
              style={{
                position: "absolute",
                top: 0,
                right: 0,
                width: 800,
                maxWidth: "100%",
                height: 800,
                background: `color-mix(in srgb, ${token.colorPrimary} 10%, transparent)`,
                borderRadius: "50%",
                filter: "blur(120px)",
                transform: "translate(50%, -50%)",
              }}
              aria-hidden="true"
            />
            <div
              style={{
                position: "absolute",
                bottom: 0,
                left: 0,
                width: 600,
                maxWidth: "100%",
                height: 600,
                background: `color-mix(in srgb, ${token.colorPrimary} 90%, transparent)`,
                borderRadius: "50%",
                filter: "blur(100px)",
                transform: "translate(-25%, 50%)",
              }}
              aria-hidden="true"
            />

            {/* Pattern Overlay */}
            <div
              style={{
                position: "absolute",
                inset: 0,
                opacity: 0.03,
                backgroundImage: "url(/textures/noise.svg)",
              }}
              aria-hidden="true"
            />

            <div style={{ position: "relative", zIndex: 10 }}>
              <Link
                href="/"
                className="payu-focus-ring"
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 12,
                  width: "fit-content",
                  margin: 0,
                }}
              >
                <div
                  style={{
                    width: 40,
                    height: 40,
                    borderRadius: 12,
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                    overflow: "hidden",
                  }}
                >
                  <Image
                    src="/logo.svg"
                    alt="PayU Brand Logo"
                    width={40}
                    height={40}
                    priority
                  />
                </div>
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
                      fontWeight: 600,
                      letterSpacing: "-0.025em",
                      color: BRAND_PANEL_FG,
                    }}
                  >
                    PayU
                  </span>
                  {tagline && (
                    <span
                      style={{
                        fontSize: 12,
                        fontWeight: 500,
                        color: `color-mix(in srgb, ${token.colorTextLightSolid} 70%, transparent)`,
                      }}
                    >
                      {tagline}
                    </span>
                  )}
                </span>
              </Link>
            </div>

            <div
              style={{
                position: "relative",
                zIndex: 10,
                maxWidth: 512,
                textAlign: "left",
              }}
            >
              <div
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  gap: 8,
                  padding: "4px 12px",
                  borderRadius: 9999,
                  background: `color-mix(in srgb, ${token.colorPrimaryActive} 70%, transparent)`,
                  border: `1px solid ${token.colorPrimaryBorder}`,
                  color: BRAND_PANEL_FG,
                  fontSize: 12,
                  fontWeight: 600,
                  letterSpacing: "0.1em",
                  textTransform: "uppercase",
                  marginBottom: 16,
                }}
              >
                <ShieldCheck style={{ width: 16, height: 16 }} />
                <span>{t("branding.tag")}</span>
              </div>
              <Title
                level={1}
                style={{
                  fontSize: 40,
                  fontWeight: 700,
                  lineHeight: 1.1,
                  letterSpacing: "-0.025em",
                  margin: 0,
                  // The brand panel is always dark: antd's heading colour would
                  // render dark-on-dark here, so the panel's ink is explicit.
                  color: BRAND_PANEL_FG,
                }}
              >
                {title}
              </Title>
              <Text
                style={{
                  fontSize: 18,
                  color: `color-mix(in srgb, ${token.colorTextLightSolid} 75%, transparent)`,
                  lineHeight: 1.6,
                }}
              >
                {description}
              </Text>

              <div style={{ paddingTop: 32 }}>
                <Space orientation="vertical" size={16}>
                  {(
                    features ?? [
                      t("branding.features.encryption"),
                      t("branding.features.monitoring"),
                      t("branding.features.qris"),
                    ]
                  ).map((feature, i) => (
                    <div
                      key={i}
                      style={{
                        display: "flex",
                        alignItems: "center",
                        gap: 12,
                        color: BRAND_PANEL_FG,
                      }}
                    >
                      <CheckCircle2
                        style={{
                          width: 20,
                          height: 20,
                          color: LIME_ACCENT,
                          flexShrink: 0,
                        }}
                      />
                      <span style={{ fontWeight: 500 }}>{feature}</span>
                    </div>
                  ))}
                </Space>
              </div>
            </div>

            <div
              style={{
                position: "relative",
                zIndex: 10,
                color: token.colorTextSecondary,
                fontSize: 12,
                fontFamily: "monospace",
                textAlign: "center",
              }}
            >
              {t("branding.footer")}
            </div>
          </Col>

          {/* Right Panel - the screen's form */}
          <Col
            xs={24}
            lg={12}
            style={{
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              padding: "48px 40px",
              background: "var(--ant-color-bg-container)",
              position: "relative",
            }}
          >
            <div style={{ width: "100%", maxWidth: 420 }}>{children}</div>
          </Col>
        </Row>
      </main>
    </>
  );
}
