"use client";

import { Link, createLocaleHref } from "@/lib/navigation";
import { useTranslations } from "next-intl";
import { Menu, X } from "@/components/icons";
import { Button, Flex } from "antd";
import { useEffect, useState } from "react";
import { flushSync } from "react-dom";
import { withViewTransition } from "@/lib/motion";

export const NAV_TARGETS = ["fitur", "cara-kerja", "keamanan"] as const;

// Design hairline is `--line-strong`; derive it from the theme text colour.
const HAIRLINE = "color-mix(in srgb, var(--ant-color-text) 25%, transparent)";

export interface LandingNavProps {
  /** Brand mark rendered by the server (serializable node). */
  brand: React.ReactNode;
}

/**
 * Landing nav-bar (figcraft/web/index.html `mkt-nav`): transparent over the
 * hero gradient, blurred hairline after scroll, 13/500 links, pill `Masuk`
 * ghost + emerald `Buka rekening →` actions.
 * The ONLY client leaf in the landing header - everything else is server.
 */
export function LandingNav({ brand }: LandingNavProps) {
  const t = useTranslations("landing");
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [scrolled, setScrolled] = useState(false);
  const [activeSection, setActiveSection] = useState<string | null>(null);

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  useEffect(() => {
    const sections = NAV_TARGETS
      .map((id) => document.getElementById(id))
      .filter((el): el is HTMLElement => el !== null);
    if (sections.length === 0 || typeof IntersectionObserver === "undefined") return;
    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((entry) => entry.isIntersecting)
          .sort((a, b) => b.intersectionRatio - a.intersectionRatio)[0];
        if (visible) setActiveSection(visible.target.id);
      },
      { rootMargin: "-25% 0px -60% 0px", threshold: [0, 0.25, 0.5] },
    );
    sections.forEach((section) => observer.observe(section));
    return () => observer.disconnect();
  }, []);

  const toggleMobileMenu = () =>
    withViewTransition(() => flushSync(() => setMobileMenuOpen((open) => !open)));

  const handleNavClick = (e: React.MouseEvent, targetId: string) => {
    e.preventDefault();
    const reduceMotion =
      typeof window !== "undefined" &&
      window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    setActiveSection(targetId);
    document.getElementById(targetId)?.scrollIntoView({
      behavior: reduceMotion ? "auto" : "smooth",
    });
    if (mobileMenuOpen) toggleMobileMenu();
  };

  const navLabels: Record<(typeof NAV_TARGETS)[number], string> = {
    fitur: t("nav.features"),
    "cara-kerja": t("nav.how"),
    keamanan: t("nav.security"),
  };

  const arrowSvg = (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" style={{ width: 16, height: 16 }}>
      <path d="M5 12h14" />
      <path d="m13 6 6 6-6 6" />
    </svg>
  );

  return (
    <header
      style={{
        position: "sticky",
        top: 0,
        zIndex: 50,
        borderBottom: `1px solid ${scrolled ? HAIRLINE : "transparent"}`,
        background: scrolled ? "color-mix(in srgb, var(--ant-color-bg-layout) 86%, transparent)" : "transparent",
        backdropFilter: scrolled ? "blur(16px)" : undefined,
      }}
    >
      <style>{`
        .payu-landing-bar { height: 76px !important; }
        .payu-landing-links { display: none !important; }
        .payu-landing-ctas { display: none !important; }
        @media (min-width: 640px) {
          .payu-landing-ctas { display: inline-flex !important; }
        }
        @media (min-width: 861px) {
          .payu-landing-links { display: inline-flex !important; }
          .payu-landing-burger { display: none !important; }
        }
      `}</style>
      <Flex
        align="center"
        justify="space-between"
        gap={16}
        className="payu-landing-bar"
        style={{ maxWidth: 1240, margin: "0 auto", padding: "0 20px" }}
      >
        <Flex align="center" gap={24} style={{ minWidth: 0 }}>
          <Link
            href={"/"}
            aria-label="PayU, beranda"
            style={{ cursor: "pointer", textDecoration: "none", color: "inherit", display: "inline-flex", alignItems: "center", minHeight: 44 }}
          >
            {brand}
          </Link>

          <Flex
            component="nav"
            align="center"
            gap={12}
            aria-label="Navigasi utama"
            className="payu-landing-links"
          >
            {NAV_TARGETS.map((target) => {
              const active = activeSection === target;
              return (
                <Button
                  key={target}
                  type="text"
                  href={`#${target}`}
                  aria-current={active ? "location" : undefined}
                  onClick={(e) => handleNavClick(e, target)}
                  style={{
                    fontWeight: active ? 600 : 500,
                    fontSize: 13,
                    color: active ? "var(--ant-color-primary-text)" : "var(--ant-color-text-secondary)",
                    boxShadow: active ? "inset 0 -2px 0 var(--ant-color-primary)" : undefined,
                    padding: "0 8px",
                    height: 44,
                  }}
                >
                  {navLabels[target]}
                </Button>
              );
            })}
            <Link
              href="/support"
              style={{
                cursor: "pointer",
                textDecoration: "none",
                fontSize: 13,
                fontWeight: 500,
                color: "var(--ant-color-text-secondary)",
                display: "inline-flex",
                alignItems: "center",
                height: 44,
                padding: "0 8px",
              }}
            >
              {t("nav.support")}
            </Link>
          </Flex>
        </Flex>

        <Flex align="center" gap={8}>
          <span className="payu-landing-ctas" style={{ gap: 8, alignItems: "center" }}>
            <Button
              href={createLocaleHref("/login")}
              type="default"
              style={{ height: 44, padding: "0 18px", borderRadius: 9999, borderColor: HAIRLINE, background: "transparent", fontSize: 13, fontWeight: 600 }}
            >
              {t("nav.login")}
            </Button>
            <Button
              href={createLocaleHref("/onboarding")}
              type="primary"
              style={{ height: 44, padding: "0 18px", borderRadius: 9999, fontSize: 13, fontWeight: 600 }}
            >
              <span style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
                {t("nav.openAccount")}
                {arrowSvg}
              </span>
            </Button>
          </span>
          <Button
            type="text"
            className="payu-landing-burger"
            onClick={toggleMobileMenu}
            aria-expanded={mobileMenuOpen}
            aria-label={mobileMenuOpen ? "Tutup menu navigasi" : "Buka menu navigasi"}
            icon={
              mobileMenuOpen ? (
                <X style={{ fontSize: 20 }} />
              ) : (
                <Menu style={{ fontSize: 20 }} />
              )
            }
            style={{ width: 44, height: 44 }}
          />
        </Flex>
      </Flex>

      {mobileMenuOpen && (
        <nav
          aria-label="Mobile"
          style={{
            borderTop: `1px solid ${HAIRLINE}`,
            background: "var(--ant-color-bg-container)",
            viewTransitionName: "landing-mobile-nav",
          }}
        >
          <Flex
            vertical
            gap={4}
            style={{ maxWidth: 1200, margin: "0 auto", padding: "16px" }}
          >
            {NAV_TARGETS.map((target) => (
              <Button
                key={target}
                type="text"
                href={`#${target}`}
                aria-current={activeSection === target ? "location" : undefined}
                onClick={(e) => handleNavClick(e, target)}
                style={{
                  justifyContent: "flex-start",
                  height: 44,
                  fontWeight: 600,
                  fontSize: 14,
                  color: activeSection === target ? "var(--ant-color-primary-text)" : undefined,
                }}
              >
                {navLabels[target]}
              </Button>
            ))}
            <Link
              href="/support"
              style={{
                cursor: "pointer",
                textDecoration: "none",
                height: 44,
                display: "flex",
                alignItems: "center",
                padding: "0 15px",
                fontWeight: 600,
                fontSize: 14,
                borderRadius: 8,
              }}
            >
              {t("nav.support")}
            </Link>
            <Flex gap={10} style={{ marginTop: 8 }}>
              <Button href={createLocaleHref("/login")} type="default" block style={{ flex: 1, borderRadius: 9999 }}>
                {t("nav.login")}
              </Button>
              <Button href={createLocaleHref("/onboarding")} type="primary" block style={{ flex: 1, borderRadius: 9999 }}>
                {t("nav.openAccount")}
              </Button>
            </Flex>
          </Flex>
        </nav>
      )}
    </header>
  );
}
