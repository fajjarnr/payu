import { Link, createLocaleHref } from "@/lib/navigation";
import { getTranslations } from "next-intl/server";
import { Button, Flex } from "antd";
import { LandingNav } from "@/components/landing/LandingNav";
import { SkipLink } from "@/lib/a11y";
import { ConverterCard } from "@/components/landing/ConverterCard";
import { LandingIcon, type LandingIconName } from "@/components/landing/LandingIcon";
import { INK_SURFACE, LIME_ACCENT, ON_LIME } from "@/theme/tokens";
import type { CSSProperties, ReactNode } from "react";

const CONTENT_WIDTH = 1200;
const BRAND_MUTED = "rgba(242, 251, 234, 0.72)";
const LIME_MUTED = "rgba(18, 51, 13, 0.72)";

type Tone = "plain" | "brand" | "lime";

interface FeatureProps {
  span: 7 | 5 | 4;
  tone?: Tone;
  icon: LandingIconName;
  title: string;
  desc: string;
  children?: ReactNode;
}

/**
 * Bento card (`feature` in figcraft/web/index.html): icon tile, copy, and a
 * decorative figure pinned to the bottom edge.
 */
function Feature({ span, tone = "plain", icon, title, desc, children }: FeatureProps) {
  const surface: CSSProperties =
    tone === "brand"
      ? { background: "var(--ant-color-primary)", borderColor: "var(--ant-color-primary)", color: "var(--ant-color-bg-container)" }
      : tone === "lime"
        ? { background: LIME_ACCENT, borderColor: LIME_ACCENT, color: ON_LIME }
        : {};

  const iconTile: CSSProperties =
    tone === "brand"
      ? { background: "rgba(159, 232, 112, 0.16)", color: LIME_ACCENT }
      : tone === "lime"
        ? { background: "rgba(18, 51, 13, 0.1)", color: ON_LIME }
        : { background: "var(--ant-color-primary-bg)", color: "var(--ant-color-primary-text)" };

  return (
    <article
      className={`payu-mkt-feature payu-span-${span} payu-mkt-reveal`}
      style={{
        position: "relative",
        overflow: "hidden",
        display: "flex",
        flexDirection: "column",
        justifyContent: "space-between",
        gap: 24,
        minHeight: 220,
        padding: 24,
        borderRadius: 24,
        border: "1px solid var(--ant-color-border-secondary)",
        background: "var(--ant-color-bg-container)",
        ...surface,
      }}
    >
      <div>
        <span
          style={{
            display: "grid",
            placeItems: "center",
            width: 44,
            height: 44,
            borderRadius: 12,
            ...iconTile,
          }}
        >
          <LandingIcon name={icon} style={{ fontSize: 22 }} />
        </span>
        <h3 style={{ margin: "16px 0 0", fontSize: 18, letterSpacing: "-0.02em" }}>{title}</h3>
        <p
          style={{
            margin: "8px 0 0",
            maxWidth: "44ch",
            fontSize: 13,
            color:
              tone === "brand"
                ? BRAND_MUTED
                : tone === "lime"
                  ? LIME_MUTED
                  : "var(--ant-color-text-secondary)",
          }}
        >
          {desc}
        </p>
      </div>
      {children ? (
        <div
          aria-hidden="true"
          style={{ display: "flex", alignItems: "flex-end", justifyContent: "space-between", gap: 16 }}
        >
          {children}
        </div>
      ) : null}
    </article>
  );
}

/**
 * Marketing landing: composition follows figcraft/web/index.html (hero with
 * the converter, bento feature grid, three-step row, security band, lime CTA
 * band, multi-column footer). Server Component; the only client leaves are
 * `LandingNav` (mobile menu + smooth scroll), `ConverterCard` (demo-local
 * amount state) and `LandingIcon` (antd icons are client-only).
 */
export default async function LandingPage() {
  const t = await getTranslations("landing");

  const steps = [1, 2, 3].map((n) => ({
    title: t(`steps.step${n}.title` as "steps.step1.title"),
    desc: t(`steps.step${n}.desc` as "steps.step1.desc"),
  }));
  const securityItems = [t("security.item1"), t("security.item2"), t("security.item3"), t("security.item4")];

  const footerGroups = [
    {
      title: t("footer.produk"),
      links: [
        { href: "/transfer", label: t("footer.transfer") },
        { href: "/qris", label: t("footer.qris") },
        { href: "/pockets", label: t("footer.pocket") },
        { href: "/investments", label: t("footer.invest") },
      ],
    },
    {
      title: t("footer.bantuan"),
      links: [
        { href: "/support", label: t("footer.help") },
        { href: "/support", label: t("footer.status") },
        { href: "/merchant", label: t("footer.merchant") },
        { href: "/security", label: t("footer.securityLink") },
      ],
    },
    {
      title: t("footer.legal"),
      links: [
        { href: "/legal/terms", label: t("footer.terms") },
        { href: "/legal/privacy", label: t("footer.privacy") },
        { href: "/legal/terms", label: t("footer.compliance") },
      ],
    },
  ];

  const brandMark = (
    <Flex align="center" gap={10}>
      <span
        aria-hidden="true"
        style={{
          display: "grid",
          placeItems: "center",
          width: 40,
          height: 40,
          flex: "none",
          borderRadius: 12,
          background: "var(--ant-color-primary)",
          color: LIME_ACCENT,
        }}
      >
        <svg viewBox="0 0 24 24" fill="none" style={{ width: 22, height: 22 }}>
          <path d="M5.5 6v6a6.5 6.5 0 0 0 13 0V6" stroke="currentColor" strokeWidth="2.6" strokeLinecap="round" />
          <path d="M12 2.5c2.6.7 4.3 2.3 4.8 4.7-2.4.4-4.1-.9-4.8-4.7Z" fill="currentColor" opacity="0.85" />
        </svg>
      </span>
      <span style={{ fontWeight: 700, fontSize: 22, letterSpacing: "-0.04em", lineHeight: 1 }}>
        Pay<span style={{ color: "var(--ant-color-primary-hover)" }}>U</span>
      </span>
    </Flex>
  );

  const checkSvg = (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M20 6 9 17l-5-5" />
    </svg>
  );

  const arrowSvg = (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" style={{ width: 18, height: 18 }}>
      <path d="M5 12h14" />
      <path d="m13 6 6 6-6 6" />
    </svg>
  );

  return (
    <Flex vertical style={{ minHeight: "100vh", background: "var(--ant-color-bg-layout)", color: "var(--ant-color-text)", fontSize: 15 }}>
      <style>{`
        .payu-mkt-grid { display: grid; grid-template-columns: repeat(12, 1fr); gap: 16px; }
        .payu-mkt-container { max-width: ${CONTENT_WIDTH + 40}px; margin-inline: auto; padding-inline: 20px; }
        .payu-mkt-grid > .payu-mkt-feature { grid-column: span 12; }
        .payu-mkt-steps { display: grid; grid-template-columns: 1fr; border-top: 1px solid var(--ant-color-border-secondary); }
        .payu-mkt-step { padding: 24px 0 0; border-bottom: 1px solid var(--ant-color-border-secondary); }
        .payu-mkt-step:last-child { border-bottom: 0; }
        .payu-mkt-footer { display: grid; grid-template-columns: 1fr 1fr; gap: 32px; }
        .payu-mkt-security { display: grid; grid-template-columns: 1fr; gap: 24px; align-items: center; }
        @media (min-width: 768px) {
          .payu-mkt-steps { grid-template-columns: repeat(3, 1fr); }
          .payu-mkt-step { padding: 32px 24px 0 0; border-right: 1px solid var(--ant-color-border-secondary); border-bottom: 0; }
          .payu-mkt-step + .payu-mkt-step { padding-left: 24px; }
          .payu-mkt-step:last-child { border-right: 0; padding-right: 0; }
          .payu-mkt-footer { grid-template-columns: 1.4fr repeat(3, 1fr); }
          .payu-mkt-security { grid-template-columns: 1.1fr 0.9fr; gap: clamp(24px, 4vw, 64px); }
        }
        @media (min-width: 1024px) {
          .payu-mkt-grid > .payu-span-7 { grid-column: span 7; }
          .payu-mkt-grid > .payu-span-5 { grid-column: span 5; }
          .payu-mkt-grid > .payu-span-4 { grid-column: span 4; }
        }
        @keyframes payu-mkt-reveal-in {
          from { opacity: 0; transform: translateY(16px); }
          to { opacity: 1; transform: translateY(0); }
        }
        @keyframes payu-mkt-hero-in {
          from { opacity: 0; transform: translateY(12px); }
          to { opacity: 1; transform: translateY(0); }
        }
        .payu-mkt-hero-enter {
          animation: payu-mkt-hero-in 520ms var(--ease-arrive, cubic-bezier(0.16, 1, 0.3, 1)) both;
        }
        @supports (animation-timeline: view()) {
          .payu-mkt-reveal {
            animation: payu-mkt-reveal-in linear both;
            animation-timeline: view();
            animation-range: entry 8% cover 32%;
          }
        }
        @media (prefers-reduced-motion: reduce) {
          .payu-mkt-reveal,
          .payu-mkt-hero-enter {
            animation: none;
            opacity: 1;
            transform: none;
          }
        }
      `}</style>

      <SkipLink href="#main-content" />
      <LandingNav brand={brandMark} />

      <main id="main-content" style={{ flex: 1 }}>
        {/* Hero: display headline, CTA, trust note, converter. */}
        <section style={{ position: "relative", padding: "clamp(32px, 5vw, 72px) 0 clamp(40px, 5vw, 64px)", overflowX: "clip" }}>
          <div
            aria-hidden="true"
            style={{
              position: "absolute",
              inset: "-80px 0 auto 0",
              height: 560,
              pointerEvents: "none",
              background:
                "radial-gradient(58% 62% at 50% 0%, rgba(159, 232, 112, 0.32), transparent 70%), radial-gradient(40% 50% at 85% 20%, rgba(5, 77, 40, 0.1), transparent 70%)",
            }}
          />
          <div
            className="payu-mkt-container"
            style={{
              position: "relative",
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              textAlign: "center",
            }}
          >
            <h1
              className="payu-display"
              style={{
                margin: 0,
                maxWidth: "15ch",
                fontSize: "clamp(46px, 6.4vw, 92px)",
                lineHeight: 0.96,
                letterSpacing: "-0.04em",
                fontWeight: 600,
                textWrap: "balance",
              }}
            >
              {t("hero.title")}{" "}
              <em style={{ fontStyle: "normal", color: "var(--ant-color-primary-hover)", whiteSpace: "nowrap" }}>
                {t("hero.titleEm")}
              </em>
            </h1>
            <p
              className="payu-mkt-hero-enter"
              style={{
                margin: "20px 0 0",
                maxWidth: "52ch",
                fontSize: "clamp(16px, 1.3vw, 18px)",
                color: "var(--ant-color-text-secondary)",
                textWrap: "pretty",
                animationDelay: "70ms",
              }}
            >
              {t("hero.subtitle")}
            </p>
            <Flex
              wrap
              justify="center"
              className="payu-mkt-hero-enter"
              style={{ marginTop: 28, animationDelay: "130ms" }}
            >
              <Button
                href={createLocaleHref("/onboarding")}
                type="primary"
                size="large"
                style={{ height: 54, padding: "0 26px", borderRadius: 9999, fontSize: 15 }}
              >
                <span style={{ display: "inline-flex", alignItems: "center", gap: 8 }}>
                  {t("hero.cta")}
                  {arrowSvg}
                </span>
              </Button>
            </Flex>
            <p
              className="payu-mkt-hero-enter"
              style={{
                margin: "14px 0 0",
                display: "inline-flex",
                alignItems: "center",
                gap: 7,
                fontSize: 13,
                color: "var(--ant-color-text-tertiary)",
                animationDelay: "180ms",
              }}
            >
              <span aria-hidden="true" style={{ display: "inline-flex", width: 14, height: 14 }}>
                {checkSvg}
              </span>
              {t("hero.note")}
            </p>

            <div
              className="payu-mkt-hero-enter"
              style={{ width: "min(560px, 100%)", marginTop: "clamp(32px, 4vw, 48px)", animationDelay: "230ms" }}
            >
              <ConverterCard />
            </div>
          </div>
        </section>

        {/* Features: bento grid. */}
        <section id="fitur" style={{ scrollMarginTop: 96, padding: "clamp(48px, 7vw, 96px) 0" }}>
          <div className="payu-mkt-container">
            <div style={{ maxWidth: 720, marginBottom: "clamp(28px, 4vw, 48px)" }}>
              <h2 style={{ margin: 0, fontSize: "clamp(30px, 3.4vw, 48px)", letterSpacing: "-0.045em", lineHeight: 1.02 }}>
                {t("features.title")}
              </h2>
              <p style={{ margin: "16px 0 0", maxWidth: "58ch", color: "var(--ant-color-text-secondary)" }}>
                {t("features.subtitle")}
              </p>
            </div>

            <div className="payu-mkt-grid">
              <Feature span={7} icon="barChart3" title={t("features.analytics.title")} desc={t("features.analytics.desc")}>
                <svg viewBox="0 0 320 90" width="100%" height="90" aria-hidden="true">
                  <defs>
                    <linearGradient id="payu-landing-chart" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0" style={{ stopColor: "var(--ant-color-primary-text)", stopOpacity: 0.25 }} />
                      <stop offset="1" style={{ stopColor: "var(--ant-color-primary-text)", stopOpacity: 0 }} />
                    </linearGradient>
                  </defs>
                  <path
                    d="M0 70 C40 66 56 48 84 52 S130 68 160 52 206 24 240 30 288 14 320 10 L320 90 L0 90 Z"
                    fill="url(#payu-landing-chart)"
                  />
                  <path
                    d="M0 70 C40 66 56 48 84 52 S130 68 160 52 206 24 240 30 288 14 320 10"
                    fill="none"
                    stroke="var(--ant-color-primary-text)"
                    strokeWidth="3"
                    strokeLinecap="round"
                  />
                </svg>
              </Feature>

              <Feature span={5} tone="brand" icon="qrCode" title={t("features.qris.title")} desc={t("features.qris.desc")}>
                <svg viewBox="0 0 120 120" width="88" height="88" aria-hidden="true" fill="currentColor" style={{ color: LIME_ACCENT, marginLeft: "auto" }}>
                  <rect x="0" y="0" width="34" height="34" rx="6" fill="none" stroke="currentColor" strokeWidth="7" />
                  <rect x="12" y="12" width="10" height="10" rx="2" />
                  <rect x="86" y="0" width="34" height="34" rx="6" fill="none" stroke="currentColor" strokeWidth="7" />
                  <rect x="98" y="12" width="10" height="10" rx="2" />
                  <rect x="0" y="86" width="34" height="34" rx="6" fill="none" stroke="currentColor" strokeWidth="7" />
                  <rect x="12" y="98" width="10" height="10" rx="2" />
                  <rect x="48" y="0" width="8" height="8" />
                  <rect x="64" y="8" width="8" height="8" />
                  <rect x="48" y="24" width="8" height="8" />
                  <rect x="72" y="24" width="8" height="8" />
                  <rect x="0" y="48" width="8" height="8" />
                  <rect x="16" y="56" width="8" height="8" />
                  <rect x="32" y="48" width="8" height="8" />
                  <rect x="8" y="72" width="8" height="8" />
                  <rect x="48" y="48" width="8" height="8" />
                  <rect x="64" y="56" width="8" height="8" />
                  <rect x="80" y="48" width="8" height="8" />
                  <rect x="96" y="64" width="8" height="8" />
                  <rect x="56" y="72" width="8" height="8" />
                  <rect x="72" y="88" width="8" height="8" />
                  <rect x="48" y="96" width="8" height="8" />
                  <rect x="96" y="96" width="8" height="8" />
                  <rect x="112" y="80" width="8" height="8" />
                </svg>
              </Feature>

              <Feature span={4} icon="wallet" title={t("features.pockets.title")} desc={t("features.pockets.desc")}>
                <div style={{ width: "100%", display: "flex", flexDirection: "column", gap: 8 }}>
                  <Flex justify="space-between" gap={16}>
                    <span style={{ fontSize: 13, color: "var(--ant-color-text-secondary)" }}>{t("features.pockets.emergency")}</span>
                    <strong style={{ fontSize: 13, fontVariantNumeric: "tabular-nums" }}>{t("features.pockets.emergencyAmount")}</strong>
                  </Flex>
                  <div style={{ height: 8, borderRadius: 9999, background: "var(--ant-color-fill-secondary)", overflow: "hidden" }}>
                    <span style={{ display: "block", height: "100%", width: "70%", background: "var(--ant-color-primary-text)" }} />
                  </div>
                  <Flex justify="space-between" gap={16}>
                    <span style={{ fontSize: 13, color: "var(--ant-color-text-secondary)" }}>{t("features.pockets.holiday")}</span>
                    <strong style={{ fontSize: 13, fontVariantNumeric: "tabular-nums" }}>{t("features.pockets.holidayAmount")}</strong>
                  </Flex>
                  <div style={{ height: 8, borderRadius: 9999, background: "var(--ant-color-fill-secondary)", overflow: "hidden" }}>
                    <span style={{ display: "block", height: "100%", width: "53%", background: LIME_ACCENT }} />
                  </div>
                </div>
              </Feature>

              <Feature span={4} icon="receiptText" title={t("features.bills.title")} desc={t("features.bills.desc")}>
                <div style={{ width: "100%", display: "flex", flexDirection: "column", gap: 10 }}>
                  <Flex align="center" gap={10}>
                    <span
                      style={{
                        display: "grid",
                        placeItems: "center",
                        width: 36,
                        height: 36,
                        flex: "none",
                        borderRadius: 9999,
                        background: "var(--ant-color-primary-bg)",
                        color: "var(--ant-color-primary-text)",
                        fontSize: 16,
                      }}
                    >
                      <LandingIcon name="receiptText" />
                    </span>
                    <span style={{ minWidth: 0, flex: 1 }}>
                      <span style={{ display: "block", fontSize: 13, fontWeight: 600 }}>{t("features.bills.electric")}</span>
                      <span style={{ display: "block", fontSize: 12, color: "var(--ant-color-text-secondary)" }}>{t("features.bills.electricDue")}</span>
                    </span>
                    <strong style={{ fontSize: 13, fontVariantNumeric: "tabular-nums" }}>{t("features.bills.electricAmount")}</strong>
                  </Flex>
                  <Flex align="center" gap={10}>
                    <span
                      style={{
                        display: "grid",
                        placeItems: "center",
                        width: 36,
                        height: 36,
                        flex: "none",
                        borderRadius: 9999,
                        background: "var(--ant-color-fill-secondary)",
                        color: "var(--ant-color-text-secondary)",
                        fontSize: 16,
                      }}
                    >
                      <LandingIcon name="globe" />
                    </span>
                    <span style={{ minWidth: 0, flex: 1 }}>
                      <span style={{ display: "block", fontSize: 13, fontWeight: 600 }}>{t("features.bills.internet")}</span>
                      <span style={{ display: "block", fontSize: 12, color: "var(--ant-color-text-secondary)" }}>{t("features.bills.internetDue")}</span>
                    </span>
                    <strong style={{ fontSize: 13, fontVariantNumeric: "tabular-nums" }}>{t("features.bills.internetAmount")}</strong>
                  </Flex>
                </div>
              </Feature>

              <Feature span={4} tone="lime" icon="globe" title={t("features.global.title")} desc={t("features.global.desc")}>
                <Flex align="center" justify="space-between" gap={16} style={{ width: "100%" }}>
                  <span style={{ fontSize: 15, fontWeight: 600, letterSpacing: "0.06em", fontVariantNumeric: "tabular-nums" }}>IDR · SGD · USD · JPY · EUR</span>
                  <strong style={{ fontSize: 18, fontVariantNumeric: "tabular-nums", whiteSpace: "nowrap" }}>{t("features.global.currencies")}</strong>
                </Flex>
              </Feature>
            </div>
          </div>
        </section>

        {/* How it works: three-step ruled row. */}
        <section id="cara-kerja" style={{ scrollMarginTop: 96, paddingBottom: "clamp(48px, 7vw, 96px)" }}>
          <div className="payu-mkt-container">
            <div style={{ maxWidth: 720, marginBottom: "clamp(28px, 4vw, 48px)" }}>
              <h2 style={{ margin: 0, fontSize: "clamp(30px, 3.4vw, 48px)", letterSpacing: "-0.045em", lineHeight: 1.02 }}>
                {t("steps.title")}
              </h2>
              <p style={{ margin: "16px 0 0", maxWidth: "58ch", color: "var(--ant-color-text-secondary)" }}>
                {t("steps.subtitle")}
              </p>
            </div>
            <div className="payu-mkt-steps">
              {steps.map((step, index) => (
                <div key={step.title} className="payu-mkt-step payu-mkt-reveal">
                  <span
                    style={{
                      fontSize: 13,
                      fontWeight: 600,
                      color: "var(--ant-color-primary-text)",
                      fontVariantNumeric: "tabular-nums",
                    }}
                  >
                    {t("steps.kicker", { n: index + 1 })}
                  </span>
                  <h3 style={{ margin: "12px 0 0", fontSize: 18 }}>{step.title}</h3>
                  <p style={{ margin: "8px 0 0", maxWidth: "34ch", fontSize: 13, color: "var(--ant-color-text-secondary)" }}>
                    {step.desc}
                  </p>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* Security band. */}
        <section id="keamanan" style={{ scrollMarginTop: 96, paddingBottom: "clamp(48px, 7vw, 96px)" }}>
          <div className="payu-mkt-container">
            <div
              className="payu-mkt-security payu-mkt-reveal"
              style={{
                position: "relative",
                isolation: "isolate",
                overflow: "hidden",
                padding: "clamp(24px, 4vw, 48px)",
                borderRadius: 24,
                background: "var(--ant-color-primary)",
                color: "var(--ant-color-bg-container)",
              }}
            >
              <div
                aria-hidden="true"
                style={{
                  position: "absolute",
                  inset: "-40% -10% auto auto",
                  width: 520,
                  height: 520,
                  borderRadius: "50%",
                  zIndex: -1,
                  background: "radial-gradient(circle at center, rgba(159, 232, 112, 0.4), transparent 62%)",
                }}
              />
              <div>
                <h2 style={{ margin: 0, fontSize: "clamp(30px, 3.4vw, 48px)", letterSpacing: "-0.045em" }}>
                  {t("security.title")}
                </h2>
                <p style={{ margin: "14px 0 0", maxWidth: "46ch", color: BRAND_MUTED }}>{t("security.desc")}</p>
                <Button
                  href={createLocaleHref("/security")}
                  style={{
                    marginTop: 20,
                    height: 44,
                    padding: "0 18px",
                    borderRadius: 9999,
                    background: LIME_ACCENT,
                    borderColor: "transparent",
                    color: ON_LIME,
                    fontWeight: 600,
                  }}
                >
                  <span style={{ display: "inline-flex", alignItems: "center", gap: 8 }}>
                    {t("security.cta")}
                    {arrowSvg}
                  </span>
                </Button>
              </div>
              <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
                {securityItems.map((item) => (
                  <div
                    key={item}
                    style={{
                      display: "flex",
                      alignItems: "center",
                      gap: 12,
                      padding: "14px 16px",
                      borderRadius: 12,
                      background: "rgba(255, 255, 255, 0.07)",
                      border: "1px solid rgba(255, 255, 255, 0.1)",
                      fontSize: 13,
                    }}
                  >
                    <span
                      style={{
                        display: "grid",
                        placeItems: "center",
                        width: 24,
                        height: 24,
                        flex: "none",
                        borderRadius: "50%",
                        background: LIME_ACCENT,
                        color: ON_LIME,
                      }}
                    >
                      <span style={{ display: "inline-flex", width: 14, height: 14 }}>{checkSvg}</span>
                    </span>
                    {item}
                  </div>
                ))}
              </div>
            </div>
          </div>
        </section>

        {/* Lime CTA band. */}
        <section style={{ paddingBottom: "clamp(48px, 7vw, 96px)" }}>
          <div className="payu-mkt-container">
            <div
              className="payu-mkt-reveal"
              style={{
                display: "flex",
                flexWrap: "wrap",
                alignItems: "center",
                justifyContent: "space-between",
                gap: 24,
                padding: "clamp(28px, 4vw, 48px)",
                borderRadius: 24,
                background: LIME_ACCENT,
                color: ON_LIME,
              }}
            >
              <div style={{ minWidth: 0, flex: "1 1 320px" }}>
                <h2 style={{ margin: 0, maxWidth: "16ch", fontSize: "clamp(30px, 3.4vw, 48px)", letterSpacing: "-0.045em" }}>
                  {t("cta.title")}
                </h2>
                <p style={{ margin: "8px 0 0", maxWidth: "44ch", color: LIME_MUTED }}>{t("cta.subtitle")}</p>
              </div>
              <Button
                href={createLocaleHref("/onboarding")}
                size="large"
                style={{
                  height: 54,
                  padding: "0 26px",
                  borderRadius: 9999,
                  background: INK_SURFACE,
                  color: LIME_ACCENT,
                  borderColor: "transparent",
                  fontWeight: 600,
                  fontSize: 15,
                }}
              >
                <span style={{ display: "inline-flex", alignItems: "center", gap: 8 }}>
                  {t("cta.button")}
                  {arrowSvg}
                </span>
              </Button>
            </div>
          </div>
        </section>
      </main>

      <footer
        style={{
          marginTop: "clamp(32px, 5vw, 64px)",
          padding: "48px 0 32px",
          borderTop: "1px solid var(--ant-color-border-secondary)",
        }}
      >
        <div className="payu-mkt-container">
          <div className="payu-mkt-footer">
            <div>
              <Link href={"/"} style={{ textDecoration: "none", color: "inherit" }}>
                {brandMark}
              </Link>
              <p style={{ margin: "12px 0 0", maxWidth: "32ch", fontSize: 13, color: "var(--ant-color-text-secondary)" }}>
                {t("footer.tagline")}
              </p>
            </div>
            {footerGroups.map((group) => (
              <div key={group.title}>
                <h4 style={{ margin: "0 0 12px", fontSize: 13, fontWeight: 600 }}>{group.title}</h4>
                <Flex vertical gap={8} component="ul" style={{ margin: 0, padding: 0, listStyle: "none" }}>
                  {group.links.map((link) => (
                    <li key={`${group.title}-${link.label}`}>
                      <Link
                        href={link.href}
                        style={{ textDecoration: "none", color: "var(--ant-color-text-secondary)", fontSize: 13 }}
                      >
                        {link.label}
                      </Link>
                    </li>
                  ))}
                </Flex>
              </div>
            ))}
          </div>
          <div
            style={{
              marginTop: 40,
              paddingTop: 24,
              borderTop: "1px solid var(--ant-color-border-secondary)",
              display: "flex",
              flexWrap: "wrap",
              gap: 16,
              justifyContent: "space-between",
              fontSize: 13,
              color: "var(--ant-color-text-tertiary)",
            }}
          >
            <span>{t("footer.copyright")}</span>
            <span>{t("footer.regulated")}</span>
          </div>
        </div>
      </footer>
    </Flex>
  );
}
