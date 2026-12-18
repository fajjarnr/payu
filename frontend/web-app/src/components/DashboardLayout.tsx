"use client";

import React, { useEffect, useState, useSyncExternalStore } from "react";
import { flushSync } from "react-dom";
import { withViewTransition } from "@/lib/motion";
import { Link, usePathname, useRouter } from "@/lib/navigation";
import {
  LayoutDashboard,
  BarChart3,
  ArrowRightLeft,
  Wallet,
  CreditCard,
  ShieldCheck,
  Settings,
  LifeBuoy,
  Bell,
  Menu as MenuIcon,
  Store,
  LogOut,
  QrCode,
  Receipt,
  TrendingUp,
  Calendar,
  History,
  Gift,
  Landmark,
  Bank,
  FileSearch,
  Partition,
  Search,
} from "@/components/icons";
import { useTranslations } from "next-intl";
import { useUIStore, useNotificationStore, useAuthStore } from "@/stores";
import { useNotifications } from "@/hooks";
import {
  Layout,
  Menu,
  Dropdown,
  Badge,
  Avatar,
  Input,
  Button,
  Drawer,
  theme,
} from "antd";
import type { MenuProps } from "antd";
import MobileNav from "./MobileNav";
import ThemeToggle from "./ThemeToggle";
import { PersonalizedGreeting } from "./personalization";
import { SkipLink } from "@/lib/a11y";
import {
  BRAND_PANEL_BG,
  LIME_ACCENT,
  ON_BRAND,
  ON_LIME,
} from "@/theme/tokens";
import { useLogout } from "@/hooks";

const { Sider, Header, Content } = Layout;

const emptySubscribe = () => () => {};

interface DashboardLayoutProps {
  children?: React.ReactNode;
  username?: string;
  onLogout?: () => void;
}

export default function DashboardLayout({
  children,
  username = "Pengguna",
  onLogout,
}: DashboardLayoutProps) {
  const t = useTranslations("nav");
  const pathname = usePathname();
  const router = useRouter();
  const logoutMutation = useLogout();
  const mode = useUIStore((s) => s.theme);
  const unreadCount = useNotificationStore((s) => s.unreadCount);
  const setUnreadCount = useNotificationStore((s) => s.setUnreadCount);
  const { token } = theme.useToken();
  const mounted = useSyncExternalStore(
    emptySubscribe,
    () => true,
    () => false,
  );
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const openDrawer = () =>
    withViewTransition(() => flushSync(() => setDrawerOpen(true)));
  const openSearch = () =>
    withViewTransition(() => flushSync(() => setSearchOpen(true)));
  const submitSearch = (value?: string) => {
    const query = (value ?? searchQuery).trim();
    if (searchOpen) {
      withViewTransition(() => flushSync(() => setSearchOpen(false)));
    }
    if (pathname.endsWith("/transactions")) {
      window.dispatchEvent(new CustomEvent("payu:transactions-search", { detail: query }));
    }
    router.push(query ? `/transactions?q=${encodeURIComponent(query)}` : "/transactions");
  };

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (!(event.metaKey || event.ctrlKey) || event.key.toLowerCase() !== "k") {
        return;
      }
      event.preventDefault();
      const input = document.getElementById("header-search") as HTMLInputElement | null;
      if (input && input.offsetParent !== null) {
        input.focus();
      } else {
        withViewTransition(() => flushSync(() => setSearchOpen(true)));
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const user = useAuthStore((state) => state.user);
  const { data: notificationsData } = useNotifications(user?.id ?? "");
  useEffect(() => {
    if (!user?.id) {
      setUnreadCount(0);
      return;
    }
    if (!Array.isArray(notificationsData)) return;
    setUnreadCount(notificationsData.filter((notification) => !notification.readAt).length);
  }, [notificationsData, setUnreadCount, user?.id]);
  const displayName = user?.fullName?.trim() || username;
  const initials =
    displayName
      .trim()
      .split(/\s+/)
      .slice(0, 2)
      .map((part) => part[0] ?? "")
      .join("")
      .toUpperCase() || "P";
  const darkSidebar = mounted && mode === "dark";
  const activeBg = darkSidebar ? LIME_ACCENT : BRAND_PANEL_BG;
  const activeFg = darkSidebar ? ON_LIME : ON_BRAND;
  const overviewMenu = [
    { href: "/dashboard", icon: LayoutDashboard, label: t("dashboard") },
    { href: "/analytics", icon: BarChart3, label: t("analytics") },
  ];

  const transactionMenu = [
    { href: "/transfer", icon: ArrowRightLeft, label: t("transfers") },
    { href: "/transactions", icon: History, label: t("sidebarHistory") },
    { href: "/scheduled-transfers", icon: Calendar, label: t("sidebarScheduled") },
    { href: "/qris", icon: QrCode, label: t("sidebarQris") },
    { href: "/bills", icon: Receipt, label: t("bills") },
    { href: "/split-bill", icon: Partition, label: t("splitBill") },
  ];

  const financeMenu = [
    { href: "/pockets", icon: Wallet, label: t("sidebarPocket") },
    { href: "/cards", icon: CreditCard, label: t("cards") },
    { href: "/investments", icon: TrendingUp, label: t("investments") },
    { href: "/exchange", icon: Landmark, label: t("exchange") },
    { href: "/lending", icon: Bank, label: t("lending") },
    { href: "/rewards", icon: Gift, label: t("rewards") },
  ];

  const otherMenu = [
    { href: "/security", icon: ShieldCheck, label: t("security") },
    { href: "/settings", icon: Settings, label: t("settings") },
    { href: "/notifications", icon: Bell, label: t("sidebarNotifications") },
    { href: "/statements", icon: FileSearch, label: t("statements") },
    { href: "/support", icon: LifeBuoy, label: t("support") },
    { href: "/merchant", icon: Store, label: t("sidebarMerchant") },
  ];

  const allMenus = [...overviewMenu, ...transactionMenu, ...financeMenu, ...otherMenu];

  // Locale prefix is always present (`/id/...`): strip the leading segment
  // before comparing. Single-locale app: only `/id` exists.
  const barePathname =
    pathname === "/id" || pathname.startsWith("/id/")
      ? pathname.replace(/^\/id(?=\/|$)/, "") || "/"
      : pathname;

  // Segment match: child routes highlight their parent menu item; the
  // dashboard special-case survives for locale-stripped root paths.
  const selectedKeys = allMenus
    .filter(
      (item) =>
        barePathname === item.href ||
        (item.href !== "/" && barePathname.startsWith(`${item.href}/`)) ||
        (item.href.endsWith("/dashboard") &&
          barePathname.endsWith("/dashboard")),
    )
    .map((item) => item.href);

  const toMenuItems = (entries: { href: string; icon: React.ElementType; label: string }[]) =>
    entries.map(({ href, icon: Icon, label }) => ({
      key: href,
      icon: <Icon className="h-5 w-5" aria-hidden="true" />,
      label: (
        <Link href={href} onClick={() => setDrawerOpen(false)}>
          {label}
        </Link>
      ),
    }));

  const menuItems: MenuProps["items"] = [
    { type: "group", label: t("groupUtama"), children: toMenuItems(overviewMenu) },
    { type: "group", label: t("groupUang"), children: toMenuItems(transactionMenu) },
    { type: "group", label: t("groupAset"), children: toMenuItems(financeMenu) },
    { type: "group", label: t("groupAkun"), children: toMenuItems(otherMenu) },
  ];

  const profileItems: MenuProps["items"] = [
    {
      key: "identity",
      disabled: true,
      label: (
        // A disabled menu item is faded to 25% by antd (1.6:1 on the
        // dropdown surface), so the identity block states its own ink.
        <div className="py-1" style={{ color: token.colorText }}>
          {/* 12px is the DESIGN.md caption size, and the description role
              clears AA (the tertiary role measured 1.6:1 on the dropdown). */}
          <p className="mb-1 text-xs font-semibold uppercase tracking-[0.3em]" style={{ color: token.colorTextDescription }}>
            Authenticated User
          </p>
          <p className="truncate text-lg font-semibold uppercase tracking-tight" style={{ color: token.colorText }}>
            {username}
          </p>
        </div>
      ),
    },
    { type: "divider" },
    {
      key: "logout",
      danger: true,
      icon: <LogOut className="h-5 w-5" aria-hidden="true" />,
      label: t("logout"),
      onClick: () => (onLogout ? onLogout() : logoutMutation.mutate()),
    },
  ];

  // FigCraft `brandMark()`: lime U-like glyph on an emerald rounded square.
  const brandMark = (
    <span
      aria-hidden="true"
      className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl"
      style={{ backgroundColor: BRAND_PANEL_BG, color: LIME_ACCENT }}
    >
      <svg
        viewBox="0 0 24 24"
        fill="none"
        className="h-[22px] w-[22px]"
        aria-hidden="true"
      >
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
  );

  const sidebarMenu = (label: string) => (
    <nav aria-label={label}>
      <Menu
        mode="inline"
        selectedKeys={selectedKeys}
        items={menuItems}
        onClick={() => setDrawerOpen(false)}
        style={{
          borderInlineEnd: "none",
          background: "transparent",
          // 44px touch floor (DESIGN.md): menu rows stretch to the minimum.
          ["--ant-menu-item-height" as string]: "44px",
        }}
      />
    </nav>
  );
  return (
    <>
      {/* ponytail: one <style> for vh->dvh fallback + responsive header/content rules;
          inline styles can't express fallback declarations or media queries. */}
      <style>{`
        .payu-full-h { height: 100vh; height: 100dvh; }
        /* One header rhythm on mobile AND desktop: padding is the only
           breakpoint delta (responsive parity, not mobile-first extension). */
        .payu-header { height: 72px !important; padding: 0 16px !important; }
        @media (min-width: 640px) {
          .payu-header { height: 72px !important; padding: 0 24px !important; }
        }
        /* Below lg the Drawer is the navigation; the Sider must not keep its
           288px column (its breakpoint observer missed the first mobile load). */
        @media (max-width: 991.98px) {
          .ant-layout-sider { display: none; }
        }
        .payu-content-inner { padding-bottom: calc(96px + env(safe-area-inset-bottom, 0px)) !important; }
        @media (min-width: 1024px) {
          .payu-content-inner { padding-bottom: 24px !important; }
        }
        .payu-sidebar-menu .ant-menu-title-content { min-height: 44px; display: inline-flex; align-items: center; }
        .payu-sidebar-menu .ant-menu-item { border-radius: 12px !important; }
        /* FigCraft .side-link.is-active: solid brand fill, light label.
           Dark theme swaps to lime with ink text (design dark-mode rule). */
        .payu-sidebar-menu .ant-menu-item-selected,
        .payu-sidebar-menu .ant-menu-item-selected:hover,
        .payu-sidebar-menu .ant-menu-item-selected:focus {
          background: ${activeBg} !important;
          color: ${activeFg} !important;
        }
        .payu-sidebar-menu .ant-menu-item-selected::after { display: none; }
        .payu-sidebar-menu .ant-menu-item-selected a,
        .payu-sidebar-menu .ant-menu-item-selected .anticon { color: ${activeFg} !important; }
        .payu-sidebar-menu .ant-menu-item:not(.ant-menu-item-selected):hover {
          background: var(--ant-color-fill-tertiary) !important;
          color: var(--ant-color-text) !important;
        }
        .payu-sidebar-menu .ant-menu-item:not(.ant-menu-item-selected):hover a { color: inherit !important; }
        .payu-sidebar-menu .ant-menu-item:focus-visible,
        .payu-sidebar-menu .ant-menu-item a:focus-visible {
          outline: 2px solid ${activeBg};
          outline-offset: 2px;
        }
      `}</style>
      <Layout hasSider className="payu-full-h" style={{ overflow: "hidden" }}>
        <Sider
          breakpoint="lg"
          collapsedWidth={0}
          collapsible
          trigger={null}
          width={288}
          theme={darkSidebar ? "dark" : "light"}
          className="payu-full-h"
          style={{
            overflowY: "auto",
            background: token.colorBgContainer,
            borderRight: `1px solid ${token.colorBorderSecondary}`,
          }}
        >
          <Link
            href="/"
            className="flex items-center gap-3 px-2 py-4"
            aria-label={t("homeBrand")}
          >
            {brandMark}
            <span className="flex min-w-0 flex-col">
              <span
                className="text-2xl font-bold leading-none tracking-tighter"
                style={{ color: token.colorText }}
              >
                PayU
              </span>
              <span
                className="mt-1 truncate text-xs"
                style={{ color: token.colorTextDescription }}
              >
                PayU Banking
              </span>
            </span>
          </Link>
          <div className="payu-sidebar-menu">{sidebarMenu(t("sidebarNav"))}</div>
        </Sider>

        <Layout className="payu-full-h" style={{ overflow: "hidden" }}>
          <Header
            className="payu-header"
            style={{
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              gap: 12,
              lineHeight: "normal",
              background: token.colorBgContainer,
              borderBottom: `1px solid ${token.colorBorderSecondary}`,
              position: "sticky",
              top: 0,
              zIndex: 30,
            }}
          >
            <div className="flex min-w-0 flex-1 items-center gap-3">
              <Button
                type="text"
                className="lg:hidden"
                icon={<MenuIcon className="h-5 w-5" aria-hidden="true" />}
                onClick={openDrawer}
                aria-label={t("openMenu")}
                data-testid="mobile-menu-trigger"
                // The header row squeezes its first group on narrow screens;
                // without this the menu button shrinks to 22px, below the 24px
                // target floor (WCAG 2.5.8) — and it is the only nav on mobile.
                style={{ width: 44, height: 44, flexShrink: 0 }}
              />
              <div className="hidden min-w-0 flex-col justify-center sm:flex">
                <PersonalizedGreeting
                  showTimeBased={true}
                  showSegment={true}
                  username={username}
                  className="text-lg font-semibold leading-tight"
                />
                <p
                  className="ml-0.5 truncate text-xs"
                  style={{ color: token.colorTextSecondary, lineHeight: 1.4, margin: 0 }}
                >
                  {mounted
                    ? new Date().toLocaleDateString("id-ID", {
                        weekday: "long",
                        day: "numeric",
                        month: "short",
                        year: "numeric",
                      })
                    : "\u00A0"}
                </p>
              </div>
            </div>

            <div className="flex shrink-0 items-center gap-2 sm:gap-4">
              {/* Below sm the header cannot hold every control: the theme
                  toggle stays available in /settings. */}
              <span className="hidden sm:contents">
                <ThemeToggle />
              </span>

              <div className="hidden shrink-0 xl:block">
                <Input
                  aria-label={t("smartSearchDesktop")}
                  id="header-search"
                  name="q"
                  data-testid="search-input"
                  placeholder="Pencarian cerdas..."
                  allowClear
                  value={searchQuery}
                  onChange={(event) => setSearchQuery(event.target.value)}
                  onPressEnter={() => submitSearch()}
                  prefix={<Search className="h-4 w-4" aria-hidden="true" />}
                  suffix={
                    <kbd
                      style={{
                        border: `1px solid ${token.colorBorderSecondary}`,
                        borderRadius: 6,
                        padding: "2px 6px",
                        fontSize: 12,
                        fontWeight: 600,
                        color: token.colorTextSecondary,
                        background: token.colorFillQuaternary,
                      }}
                    >
                      ⌘K
                    </kbd>
                  }
                  style={{
                    width: "min(320px, 30vw)",
                    height: 40,
                    borderRadius: 9999,
                    background: token.colorBgContainer,
                    borderColor: token.colorBorderSecondary,
                  }}
                />
              </div>

              {/* Below xl the inline search collapses; keyboard users reach it
                through this 44px trigger and the drawer it opens. */}
              <Button
                type="text"
                className="xl:hidden"
                data-testid="search-trigger"
                icon={<Search className="h-5 w-5" aria-hidden="true" />}
                aria-label={t("openSearch")}
                onClick={openSearch}
                style={{ width: 44, height: 44, flexShrink: 0 }}
              />

              <Badge
                count={unreadCount > 0 ? unreadCount : 0}
                overflowCount={99}
                color={token.colorPrimary}
                offset={[-4, 4]}
              >
                <Button
                  type="text"
                  data-testid="notification-button"
                  icon={<Bell className="h-5 w-5" aria-hidden="true" />}
                  aria-label={
                    unreadCount > 0
                      ? t("notificationsUnreadLabel", { count: unreadCount })
                      : t("notificationsLabel")
                  }
                  onClick={() => router.push("/notifications")}
                  style={{ width: 44, height: 44, flexShrink: 0 }}
                />
              </Badge>

              <Dropdown
                menu={{ items: profileItems }}
                trigger={["click"]}
                placement="bottomRight"
                // Render inside the header (a landmark) instead of a body
                // portal: a menu outside every landmark trips axe `region`.
                getPopupContainer={(trigger) => trigger.parentElement ?? document.body}
              >
                <Button
                  type="text"
                  data-testid="profile-menu-trigger"
                  aria-label={t("profileMenu")}
                  style={{ width: 48, height: 48, padding: 0, flexShrink: 0 }}
                >
                  <Avatar
                    size={40}
                    style={{
                      background: BRAND_PANEL_BG,
                      color: LIME_ACCENT,
                      fontSize: 14,
                      fontWeight: 700,
                    }}
                  >
                    {initials}
                  </Avatar>
                </Button>
              </Dropdown>
            </div>
          </Header>

          <Content
            id="main-content"
            style={{
              flex: 1,
              overflowY: "auto",
              overflowX: "hidden",
              // Fixed bottom bar covers content: keep focused elements scrollable clear of it (WCAG 2.4.11).
              scrollPaddingBottom: "calc(96px + env(safe-area-inset-bottom, 0px))",
              background: token.colorBgLayout,
            }}
          >
            {/* Inside the main landmark: outside it the skip link was the one
                piece of page content not contained by a landmark (axe region). */}
            <SkipLink href="#main-content" />
            {/* One content box for the whole app. The sidebar leaves 1632px at
                1920: capping at 1200 left 216px of empty margin on each side
                of a data-dense console, so the measure is 1440 (96px gutters)
                and pages must not re-implement it. */}
            <div className="payu-content-inner mx-auto w-full max-w-[1440px] px-4 py-4 sm:px-6 sm:py-6">
              {children}
            </div>
          </Content>
        </Layout>

        <Drawer
          placement="left"
          open={drawerOpen}
          onClose={() => setDrawerOpen(false)}
          size={288}
          title={
            // Drawer swaps places with the Sider below lg; its brand visual
            // stays out of the a11y tree so only one logo landmark exists.
            // The sr-only name gives the dialog its accessible name.
            <span className="flex items-center gap-3 px-2 py-4">
              <span aria-hidden="true" className="flex items-center gap-3">
                {brandMark}
                <span className="flex flex-col">
                  <span
                    className="text-xl font-bold leading-none"
                    style={{ color: token.colorText }}
                  >
                    PayU
                  </span>
                  <span
                    className="mt-1 text-xs"
                    style={{ color: token.colorTextDescription }}
                  >
                    PayU Banking
                  </span>
                </span>
              </span>
              <span className="sr-only">{t("mobileNavigation")}</span>
            </span>
          }
          styles={{
            header: { borderBottom: `1px solid ${token.colorBorderSecondary}` },
            body: { padding: 0, background: token.colorBgContainer },
            section: { viewTransitionName: "mobile-nav-drawer" },
          }}
        >
          {/* Its own label: the sider's nav is still in the DOM below lg,
              and two landmarks with the same name are ambiguous. */}
          <div className="payu-sidebar-menu">{sidebarMenu(t("mobileNavigation"))}</div>
        </Drawer>

        <Drawer
          placement="top"
          open={searchOpen}
          onClose={() => setSearchOpen(false)}
          size="auto"
          title="Pencarian cerdas"
          styles={{
            body: { padding: 16 },
            section: { viewTransitionName: "mobile-search-drawer" },
          }}
        >
          <Input.Search
            aria-label={t("smartSearchMobile")}
            data-testid="search-input-mobile"
            placeholder="Pencarian cerdas..."
            allowClear
            autoFocus
            className="w-full"
            value={searchQuery}
            onChange={(event) => setSearchQuery(event.target.value)}
            onSearch={(value) => submitSearch(value)}
          />
        </Drawer>

        <MobileNav />
      </Layout>
    </>
  );
}
