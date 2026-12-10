import { Link } from "@/lib/navigation";
import { getTranslations } from "next-intl/server";
import { Button, Col, Flex, Row, Tag } from "antd";
import { HeroTitle } from "@/components/landing/HeroTitle";
import { LandingNav } from "@/components/landing/LandingNav";
import { ConverterCard } from "@/components/landing/ConverterCard";
import { LandingIcon, type LandingIconName } from "@/components/landing/LandingIcon";
import { INK_SURFACE, LIME_ACCENT, ON_BRAND, ON_LIME } from "@/theme/tokens";
import type { CSSProperties, ReactNode } from "react";

const CONTENT_WIDTH = 1200;
const BRAND_TEXT = ON_BRAND;
const BRAND_MUTED = "rgba(242, 251, 234, 0.72)";
const LIME_TEXT = ON_LIME;
const LIME_MUTED = "rgba(18, 51, 13, 0.72)";

// Server-safe type: antd `Typography` and `Card` call client-only context at
// module level, so the server landing renders semantic HTML with the same
// Wise roles (display-sm 32/600, display-xs 24/600, body 16/14).
function H2({ children, style }: { children: ReactNode; style?: CSSProperties }) {
  return (
    <h2 style={{ margin: 0, fontSize: 32, fontWeight: 600, letterSpacing: "-0.96px", lineHeight: 1.2, ...style }}>
      {children}
    </h2>
  );
}

function H3({ children, style }: { children: ReactNode; style?: CSSProperties }) {
  return (
    <h3 style={{ margin: 0, fontSize: 24, fontWeight: 600, letterSpacing: "-0.48px", lineHeight: 1.3, ...style }}>
      {children}
    </h3>
  );
}

function Body({ children, style, muted }: { children: ReactNode; style?: CSSProperties; muted?: boolean }) {
  return (
    <p
      style={{
        margin: 0,
        fontSize: 16,
        lineHeight: 1.5,
        color: muted ? "var(--ant-color-text-secondary)" : undefined,
        ...style,
      }}
    >
      {children}
    </p>
  );
}

function ServerCard({ children, style }: { children: ReactNode; style?: CSSProperties }) {
  return (
    <div
      style={{
        background: "var(--ant-color-bg-container)",
        border: "1px solid var(--ant-color-border-secondary)",
        borderRadius: 24,
        padding: 24,
        height: "100%",
        ...style,
      }}
    >
      {children}
    </div>
  );
}

function SectionHead({ title, subtitle, tag }: { title: ReactNode; subtitle: string; tag?: string }) {
  return (
    <div style={{ maxWidth: 720, marginBottom: 32 }}>
      {tag ? (
        <Tag
          style={{
            margin: 0,
            border: "none",
            borderRadius: 9999,
            padding: "4px 12px",
            fontSize: 14,
            fontWeight: 600,
            background: "var(--ant-color-primary-bg)",
            color: "var(--ant-color-primary-text)",
          }}
        >
          {tag}
        </Tag>
      ) : null}
      <H2 style={{ marginTop: tag ? 16 : 0 }}>{title}</H2>
      <Body muted style={{ marginTop: 12 }}>{subtitle}</Body>
    </div>
  );
}

/**
 * Wise re-skin 2026-10-27: the landing page is a Server Component. Client
 * leaves — `LandingNav` (mobile menu + smooth scroll), `ConverterCard`
 * (demo-local amount state), `LandingIcon` (antd icons are client-only).
 * Composition follows figcraft/web/index.html: centered hero with the
 * converter below, a bento feature grid, a ruled three-step row, a security
 * band, a lime CTA band, and a light multi-column footer.
 */
export default async function LandingPage() {
  const t = await getTranslations("landing");

  const features: Array<{ icon: LandingIconName; title: string; desc: string }> = [
    { icon: "barChart3", title: t("slide2.analytics.title"), desc: t("slide2.analytics.desc") },
    { icon: "qrCode", title: t("features.qris.title"), desc: t("features.qris.desc") },
    { icon: "wallet", title: t("features.pockets.title"), desc: t("features.pockets.desc") },
    { icon: "receiptText", title: t("features.bills.title"), desc: t("features.bills.desc") },
    { icon: "globe", title: t("slide2.connectivity.title"), desc: t("slide2.connectivity.desc") },
    { icon: "shield", title: t("slide2.security.title"), desc: t("slide2.security.desc") },
  ];

  const steps = [
    { n: 1, title: t("how.step1.title"), desc: t("how.step1.desc") },
    { n: 2, title: t("how.step2.title"), desc: t("how.step2.desc") },
    { n: 3, title: t("how.step3.title"), desc: t("how.step3.desc") },
  ];

  const securityItems: Array<{ icon: LandingIconName; label: string }> = [
    { icon: "lock", label: t("secure.item1") },
    { icon: "fingerprint", label: t("secure.item2") },
    { icon: "badgeCheck", label: t("secure.item3") },
  ];

  const brandMark = (
    <Flex align="center" gap={6}>
      <span style={{ fontWeight: 700, fontSize: 20, letterSpacing: "-0.02em" }}>PayU</span>
      <span
        aria-hidden="true"
        style={{
          width: 8,
          height: 8,
          borderRadius: "50%",
          background: "var(--ant-color-primary)",
          display: "inline-block",
        }}
      />
    </Flex>
  );

  const footerLinks: Array<{ title: string; links: Array<{ href: string; label: string }> }> = [
    {
      title: t("footer.product"),
      links: [
        { href: "#features", label: t("nav.features") },
        { href: "#about", label: t("nav.about") },
      ],
    },
    {
      title: t("footer.help"),
      links: [
        { href: "/support", label: t("nav.support") },
        { href: "/login", label: t("nav.login") },
      ],
    },
    {
      title: "Legal",
      links: [
        { href: "/terms", label: t("slide4.terms") },
        { href: "/privacy", label: t("slide4.privacy") },
      ],
    },
  ];

  // Bento spans mirror the design's 7/5/4/4/4 rhythm on the 24-column grid.
  const featureSpans = [14, 10, 8, 8, 8, 24];

  return (
    <Flex
      vertical
      style={{ minHeight: "100vh", background: "var(--ant-color-bg-container)", color: "var(--ant-color-text)" }}
    >
      <LandingNav brand={brandMark} />

      <main style={{ flex: 1 }}>
        {/* Hero: centered display headline, CTAs, note, converter below. */}
        <section style={{ background: "var(--ant-color-bg-layout)", padding: "48px 0 56px" }}>
          <div
            style={{
              maxWidth: CONTENT_WIDTH,
              margin: "0 auto",
              padding: "0 16px",
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              textAlign: "center",
            }}
          >
            <Tag
              className="animate-fade-in"
              style={{
                margin: 0,
                border: "none",
                borderRadius: 9999,
                padding: "4px 12px",
                fontSize: 14,
                fontWeight: 600,
                background: "var(--ant-color-primary-bg)",
                color: "var(--ant-color-primary-text)",
              }}
            >
              {t("badge")}
            </Tag>
            <h1
              className="payu-display animate-fade-in"
              style={{
                marginTop: 24,
                marginBottom: 0,
                maxWidth: "15ch",
                fontSize: "clamp(40px, 6vw, 64px)",
                letterSpacing: "-0.055em",
                lineHeight: 0.96,
                textWrap: "balance",
                animationDelay: "80ms",
              }}
            >
              <HeroTitle rawTitle={t.raw("heroTitle") as string} />
            </h1>
            <Body
              muted
              style={{ marginTop: 20, maxWidth: 520, fontSize: 18 }}
            >
              <span className="animate-fade-in" style={{ display: "block", animationDelay: "160ms" }}>
                {t("slide4.subtitle")}
              </span>
            </Body>
            <Flex
              wrap
              justify="center"
              align="center"
              gap={12}
              className="animate-fade-in"
              style={{ marginTop: 28, animationDelay: "240ms" }}
            >
              <Link href={"/onboarding"} style={{ cursor: "pointer", textDecoration: "none" }}>
                <Button type="primary" size="large">
                  {t("getStarted")}
                </Button>
              </Link>
              <Link href={"/login"} style={{ cursor: "pointer", textDecoration: "none" }}>
                <Button type="default" size="large">
                  {t("nav.login")}
                </Button>
              </Link>
            </Flex>
            <Body muted style={{ marginTop: 14, fontSize: 12 }}>
              <span className="animate-fade-in" style={{ display: "block", animationDelay: "300ms" }}>
                {t("hero.freeAdmin")}
              </span>
            </Body>

            <div style={{ width: "min(560px, 100%)", marginTop: 40, textAlign: "left" }}>
              <ConverterCard />
            </div>
          </div>
        </section>

        {/* Features: bento grid. */}
        <section id="features" style={{ scrollMarginTop: 96, padding: "56px 0" }}>
          <div style={{ maxWidth: CONTENT_WIDTH, margin: "0 auto", padding: "0 16px" }}>
            <SectionHead
              tag={t("slide2.badge")}
              title={
                <>
                  {t("slide2.title")}{" "}
                  <span style={{ color: "var(--ant-color-primary-text)" }}>{t("slide2.titleHighlight")}</span>
                </>
              }
              subtitle={t("slide2.subtitle")}
            />

            <Row gutter={[16, 16]}>
              {features.map(({ icon, title, desc }, index) => {
                const isBrand = index === 1;
                const isLime = index === 4;
                const toneStyle = isBrand
                  ? { background: "var(--ant-color-primary-text)", borderColor: "var(--ant-color-primary-text)" }
                  : isLime
                    ? { background: "var(--ant-color-primary)", borderColor: "var(--ant-color-primary)" }
                    : undefined;
                return (
                  <Col key={title} xs={24} lg={featureSpans[index] ?? 12}>
                    <ServerCard style={toneStyle}>
                      <Flex
                        align="center"
                        justify="center"
                        style={{
                          width: 44,
                          height: 44,
                          borderRadius: 12,
                          background: isBrand
                            ? "rgba(159, 232, 112, 0.16)"
                            : isLime
                              ? "rgba(18, 51, 13, 0.1)"
                              : "var(--ant-color-primary-bg)",
                          color: isBrand
                            ? LIME_ACCENT
                            : isLime
                              ? LIME_TEXT
                              : "var(--ant-color-primary-text)",
                        }}
                      >
                        <LandingIcon name={icon} style={{ fontSize: 22 }} />
                      </Flex>
                      <H3
                        style={{
                          marginTop: 20,
                          fontSize: 20,
                          color: isBrand ? BRAND_TEXT : isLime ? LIME_TEXT : undefined,
                        }}
                      >
                        {title}
                      </H3>
                      <Body
                        muted={!isBrand && !isLime}
                        style={{
                          marginTop: 8,
                          fontSize: 14,
                          lineHeight: 1.6,
                          color: isBrand ? BRAND_MUTED : isLime ? LIME_MUTED : undefined,
                        }}
                      >
                        {desc}
                      </Body>
                    </ServerCard>
                  </Col>
                );
              })}
            </Row>
          </div>
        </section>

        {/* How it works: ruled three-step row. */}
        <section id="how" style={{ scrollMarginTop: 96, paddingBottom: 56 }}>
          <div style={{ maxWidth: CONTENT_WIDTH, margin: "0 auto", padding: "0 16px" }}>
            <style>{`@media (min-width: 768px) { .payu-step { border-right: 1px solid var(--ant-color-border-secondary); padding: 32px 24px 0 0 !important; } .payu-step + .payu-step { padding-left: 24px !important; } .payu-step:last-child { border-right: 0; padding-right: 0 !important; } }`}</style>
            <H2>{t("how.title")}</H2>
            <div style={{ borderTop: "1px solid var(--ant-color-border-secondary)", marginTop: 32 }}>
              <Row gutter={0}>
                {steps.map(({ n, title, desc }) => (
                  <Col xs={24} md={8} key={n} className="payu-step" style={{ padding: "24px 0 0", borderBottom: "1px solid var(--ant-color-border-secondary)" }}>
                    <span style={{ display: "block", fontSize: 14, fontWeight: 600, color: "var(--ant-color-primary-text)", fontVariantNumeric: "tabular-nums" }}>
                      {t("how.stepLabel", { n })}
                    </span>
                    <H3 style={{ marginTop: 12, fontSize: 20 }}>{title}</H3>
                    <Body muted style={{ marginTop: 8, fontSize: 14, maxWidth: 340 }}>
                      {desc}
                    </Body>
                  </Col>
                ))}
              </Row>
            </div>
          </div>
        </section>

        {/* Security band. */}
        <section id="about" style={{ scrollMarginTop: 96, paddingBottom: 56 }}>
          <div style={{ maxWidth: CONTENT_WIDTH, margin: "0 auto", padding: "0 16px" }}>
            <Row gutter={[48, 32]} align="middle">
              <Col xs={24} lg={12}>
                <Tag
                  style={{
                    margin: 0,
                    border: "none",
                    borderRadius: 9999,
                    padding: "4px 12px",
                    fontSize: 14,
                    fontWeight: 600,
                    background: "var(--ant-color-primary-bg)",
                    color: "var(--ant-color-primary-text)",
                  }}
                >
                  {t("slide3.badge")}
                </Tag>
                <H2 style={{ marginTop: 16 }}>
                  {t("slide3.title")} <span style={{ color: "var(--ant-color-primary-text)" }}>{t("slide3.titleHighlight")}</span>
                </H2>
                <Body muted style={{ marginTop: 16, maxWidth: 448, lineHeight: 1.6 }}>
                  {t("slide2.security.desc")}
                </Body>
                <Link href="/security" style={{ textDecoration: "none" }}>
                  <Button type="primary" style={{ marginTop: 20 }}>
                    {t("secure.cta")}
                  </Button>
                </Link>
              </Col>

              <Col xs={24} lg={12}>
                <Flex vertical gap={12} component="ul" style={{ margin: 0, padding: 0, listStyle: "none" }}>
                  {securityItems.map(({ icon, label }) => (
                    <li key={label}>
                      <Flex
                        align="center"
                        gap={16}
                        style={{ borderRadius: 16, background: "var(--ant-color-fill-quaternary)", padding: "16px 20px" }}
                      >
                        <Flex
                          align="center"
                          justify="center"
                          style={{ width: 40, height: 40, flex: "none", borderRadius: 12, background: "var(--ant-color-primary-bg)", color: "var(--ant-color-primary-text)" }}
                        >
                          <LandingIcon name={icon} style={{ fontSize: 18 }} />
                        </Flex>
                        <strong style={{ fontSize: 14, fontWeight: 600 }}>{label}</strong>
                      </Flex>
                    </li>
                  ))}
                </Flex>
              </Col>
            </Row>
          </div>
        </section>

        {/* CTA band. */}
        <section id="support" style={{ scrollMarginTop: 96, paddingBottom: 56 }}>
          <div style={{ maxWidth: CONTENT_WIDTH, margin: "0 auto", padding: "0 16px" }}>
            <div
              style={{
                background: "var(--ant-color-primary)",
                borderRadius: 24,
                padding: "clamp(24px, 4vw, 48px)",
                display: "flex",
                flexWrap: "wrap",
                alignItems: "center",
                justifyContent: "space-between",
                gap: 24,
              }}
            >
              <div style={{ minWidth: 0, flex: "1 1 320px" }}>
                <h2 style={{ margin: 0, maxWidth: "16ch", fontSize: "clamp(24px, 3vw, 32px)", fontWeight: 600, letterSpacing: "-0.045em", color: LIME_TEXT }}>
                  {t("slide4.title")} {t("slide4.titleHighlight")}
                </h2>
                <Body style={{ marginTop: 8, maxWidth: 448, color: LIME_MUTED }}>
                  {t("slide4.subtitle")}
                </Body>
              </div>
              <Link href={"/onboarding"} style={{ cursor: "pointer", textDecoration: "none" }}>
                <Button
                  size="large"
                  style={{
                    background: INK_SURFACE,
                    color: LIME_ACCENT,
                    borderColor: "transparent",
                    fontWeight: 600,
                  }}
                >
                  {t("slide4.button")}
                </Button>
              </Link>
            </div>
          </div>
        </section>
      </main>

      <footer style={{ borderTop: "1px solid var(--ant-color-border-secondary)", padding: "40px 0 28px" }}>
        <div style={{ maxWidth: CONTENT_WIDTH, margin: "0 auto", padding: "0 16px" }}>
          <Row gutter={[32, 32]}>
            <Col xs={24} md={9}>
              {brandMark}
              <Body muted style={{ marginTop: 12, fontSize: 14, lineHeight: 1.6, maxWidth: 320 }}>
                {t("footer.tagline")}
              </Body>
            </Col>
            {footerLinks.map((group) => (
              <Col xs={12} md={5} key={group.title}>
                <h4 style={{ margin: "0 0 12px", fontSize: 14, fontWeight: 600 }}>{group.title}</h4>
                <Flex vertical gap={8} component="ul" style={{ margin: 0, padding: 0, listStyle: "none" }}>
                  {group.links.map((link) => (
                    <li key={link.href}>
                      <Link
                        href={link.href}
                        style={{ textDecoration: "none", color: "var(--ant-color-text-secondary)", fontSize: 14 }}
                      >
                        {link.label}
                      </Link>
                    </li>
                  ))}
                </Flex>
              </Col>
            ))}
          </Row>
          <div
            style={{
              marginTop: 40,
              paddingTop: 24,
              borderTop: "1px solid var(--ant-color-border-secondary)",
              fontSize: 12,
              color: "var(--ant-color-text-secondary)",
            }}
          >
            © 2026 PayU. All rights reserved.
          </div>
        </div>
      </footer>
    </Flex>
  );
}
