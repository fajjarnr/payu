"use client";

import type { ReactNode } from "react";
import { Link } from "@/lib/navigation";
import { Col, Row, Space, Typography } from "antd";
import { CheckCircle2 } from "@/components/icons";
import { useTranslations } from "next-intl";
import { BRAND_PANEL_BG, BRAND_PANEL_FG, LIME_ACCENT } from "@/theme/tokens";
import { SkipLink } from "@/lib/a11y";

const { Text } = Typography;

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
 * Shared auth frame (login / forgot password / onboarding family): a
 * full-viewport split — fixed emerald brand column and a form panel — matching
 * the FigCraft auth screens. The brand column is hidden below `lg`; the form
 * panel is full width there.
 */
export default function AuthShell({
  title,
  description,
  tagline,
  features,
  children,
}: AuthShellProps) {
  const t = useTranslations("auth");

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
          {/* Brand column: fixed emerald in both themes (design surface). */}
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
              background: BRAND_PANEL_BG,
              color: BRAND_PANEL_FG,
              position: "relative",
              overflow: "hidden",
              viewTransitionName: "auth-brand-panel",
            }}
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
                pointerEvents: "none",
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
                boxShadow: `0 0 0 60px color-mix(in srgb, ${LIME_ACCENT} 5%, transparent), 0 0 0 120px color-mix(in srgb, ${LIME_ACCENT} 4%, transparent)`,
                pointerEvents: "none",
              }}
              aria-hidden="true"
            />

            <div style={{ position: "relative", zIndex: 1 }}>
              <Link
                href="/"
                className="payu-focus-ring animate-amount-settle"
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  gap: 12,
                  color: BRAND_PANEL_FG,
                }}
              >
                <span
                  style={{
                    width: 44,
                    height: 44,
                    borderRadius: 12,
                    background: LIME_ACCENT,
                    color: BRAND_PANEL_BG,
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
                  {tagline && (
                    <span
                      style={{
                        fontSize: 12,
                        fontWeight: 500,
                        color: `color-mix(in srgb, ${BRAND_PANEL_FG} 70%, transparent)`,
                      }}
                    >
                      {tagline}
                    </span>
                  )}
                </span>
              </Link>
            </div>

            <div className="animate-amount-settle" style={{ position: "relative", zIndex: 1, maxWidth: "30ch" }}>
              {/* Brand copy is marketing text, not document structure:
                  rendered before the form heading in DOM, so it must not
                  be a heading element (A11Y-AUTHSHELL-HEADING-001). */}
              <Text
                style={{
                  display: "block",
                  fontSize: "clamp(1.9rem, 3.4vw, 3rem)",
                  fontWeight: 700,
                  letterSpacing: "-0.04em",
                  lineHeight: 1.02,
                  margin: 0,
                  color: BRAND_PANEL_FG,
                }}
              >
                {title}
              </Text>
              <Text
                style={{
                  display: "block",
                  marginTop: 16,
                  maxWidth: "42ch",
                  fontSize: 18,
                  lineHeight: 1.6,
                  color: `color-mix(in srgb, ${BRAND_PANEL_FG} 75%, transparent)`,
                }}
              >
                {description}
              </Text>

              <Space orientation="vertical" size={12} style={{ marginTop: 32 }}>
                {(features ?? [
                  t("features.endToEnd"),
                  t("features.noAdminFee"),
                  t("features.ojk"),
                ]).map((feature) => (
                  <div
                    key={feature}
                    style={{
                      display: "flex",
                      alignItems: "center",
                      gap: 10,
                      fontSize: 13,
                      color: `color-mix(in srgb, ${BRAND_PANEL_FG} 86%, transparent)`,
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
                    <span>{feature}</span>
                  </div>
                ))}
              </Space>
            </div>
          </Col>

          {/* Form panel: centred column on the design's white surface. */}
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
              viewTransitionName: "auth-form-panel",
            }}
          >
            <div className="animate-amount-settle" style={{ width: "100%", maxWidth: 420 }}>
              {/* Below lg the brand column is hidden, so mobile auth screens
                  get this compact lockup: same mark and wordmark as the
                  desktop column, on the light surface, linking home. */}
              <div className="lg:hidden" style={{ marginBottom: 24 }}>
                <Link
                  href="/"
                  className="payu-focus-ring"
                  style={{
                    display: "inline-flex",
                    alignItems: "center",
                    minHeight: 44,
                    gap: 12,
                    color: "var(--ant-color-text)",
                    textDecoration: "none",
                  }}
                >
                  <span
                    style={{
                      width: 44,
                      height: 44,
                      borderRadius: 12,
                      background: LIME_ACCENT,
                      color: BRAND_PANEL_BG,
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
                    {tagline && (
                      <span
                        style={{
                          fontSize: 12,
                          fontWeight: 500,
                          color: "var(--ant-color-text-description)",
                        }}
                      >
                        {tagline}
                      </span>
                    )}
                  </span>
                </Link>
              </div>
              {children}
            </div>
          </Col>
        </Row>
      </main>
    </>
  );
}
