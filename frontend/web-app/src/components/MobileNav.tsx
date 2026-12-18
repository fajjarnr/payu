"use client";

import type { ElementType } from "react";

import { usePathname, Link } from "@/lib/navigation";
import { useTranslations } from "next-intl";
import { Home, Repeat, QrCode, History, Settings } from "@/components/icons";
import { theme } from "antd";
import { useIsAuthenticated } from "@/stores";
export interface MobileNavItem {
  href: string;
  icon: ElementType;
  label: string;
}

export default function MobileNav({ items }: { items?: MobileNavItem[] }) {
  const t = useTranslations("nav");
  const pathname = usePathname();
  const isAuthenticated = useIsAuthenticated();
  const { token } = theme.useToken();

  const navItems: MobileNavItem[] = items ?? [
    { href: "/dashboard", icon: Home, label: t("mobileHome") },
    { href: "/transfer", icon: Repeat, label: t("transfers") },
    { href: "/qris", icon: QrCode, label: t("sidebarQris") },
    { href: "/transactions", icon: History, label: t("sidebarHistory") },
    { href: "/settings", icon: Settings, label: t("groupAkun") },
  ];

  // Don't show nav on login or onboarding
  if (pathname.includes("/login") || pathname.includes("/onboarding"))
    return null;

  // Don't show if not authenticated
  if (!isAuthenticated) return null;

  // Locale prefix is always present (`/id/...`): strip the leading segment
  // before comparing. Single-locale app: only `/id` exists.
  const barePathname =
    pathname === "/id" || pathname.startsWith("/id/")
      ? pathname.replace(/^\/id(?=\/|$)/, "") || "/"
      : pathname;

  // Segment match: child routes highlight their parent tab; the dashboard
  // special-case survives for locale-stripped root paths. When several tabs
  // match (e.g. /backoffice is the parent of every admin route), the most
  // specific href wins so the root tab is not highlighted everywhere.
  const isActive = (href: string) => {
    const matches = navItems.filter(
      (item) =>
        barePathname === item.href ||
        (item.href !== "/" && barePathname.startsWith(`${item.href}/`)) ||
        (item.href.endsWith("/dashboard") &&
          barePathname.endsWith("/dashboard")),
    );
    const best = matches.reduce(
      (acc, item) => (item.href.length > acc.length ? item.href : acc),
      "",
    );
    return best === href;
  };

  return (
    <nav
      data-testid="mobile-nav"
      aria-label={t("mobileNavigation")}
      className="payu-mobile-nav fixed bottom-0 left-0 right-0 z-50 border-t px-2 pt-2 pb-[max(0.5rem,env(safe-area-inset-bottom))] sm:px-4 lg:hidden"
      style={{
        backgroundColor: token.colorBgContainer,
        borderTopColor: token.colorBorderSecondary,
        borderTopLeftRadius: 24,
        borderTopRightRadius: 24,
      }}
    >
      <ul
        className="flex w-full"
        style={{ maxWidth: 512, margin: "0 auto", listStyle: "none", padding: 0 }}
      >
        {navItems.map(({ href, icon: Icon, label }) => {
          const active = isActive(href);
          return (
            <li key={href} style={{ flex: 1, display: "flex" }}>
              <Link
                href={href}
                data-testid={`mobile-nav-${label.toLowerCase()}`}
                aria-current={active ? "page" : undefined}
                aria-label={label}
                className="payu-focus-ring flex min-h-[44px] w-full flex-col items-center justify-center gap-1 py-2"
                style={{ position: "relative" }}
              >
                {active && (
                  <span
                    data-testid="mobile-nav-active-indicator"
                    aria-hidden="true"
                    className="animate-amount-settle"
                    style={{
                      position: "absolute",
                      top: 2,
                      width: 24,
                      height: 4,
                      borderRadius: 9999,
                      backgroundColor: "var(--ant-color-primary)",
                      viewTransitionName: "mobile-nav-active-indicator",
                    }}
                  />
                )}
                <Icon
                  key={active ? "active" : "idle"}
                  className={
                    active
                      ? "animate-amount-settle h-5 w-5 shrink-0 stroke-[2.5px] sm:h-6 sm:w-6"
                      : "h-5 w-5 shrink-0 stroke-[2px] sm:h-6 sm:w-6"
                  }
                  aria-hidden="true"
                />
                <span
                  className="w-full truncate px-1 text-center leading-none"
                  style={{ fontSize: 13, fontWeight: active ? 700 : 600 }}
                >
                  {label}
                </span>
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
