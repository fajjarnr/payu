"use client";

import React, { useEffect, useRef, useState } from "react";
import { Link, createLocaleHref } from "@/lib/navigation";
import { usePathname } from "@/lib/navigation";
import {
  Users,
  AlertTriangle,
  Headphones,
  FileText,
  ClipboardCheck,
  Gift,
  TrendingUp,
  Store,
  Globe,
  Lock,
  LayoutDashboard,
  Search,
  Bell,
  Menu,
} from "@/components/icons";
import {
  BRAND_PANEL_BG,
  BRAND_PANEL_FG,
  BRAND_PANEL_MUTED,
  LIME_ACCENT,
  ON_BRAND,
  ON_LIME,
} from "@/theme/tokens";
import ThemeToggle from "@/components/ThemeToggle";
import MobileNav from "@/components/MobileNav";
import {
  Avatar,
  Button,
  Flex,
  Input,
  Layout,
  Menu as AntMenu,
  Modal,
  Space,
  Typography,
  type InputRef,
} from "antd";

const GROUP_ORDER = ["OPERASIONAL", "KONTEN", "KEPATUHAN"];

const GROUP_LABELS: Record<string, string> = {
  OPERASIONAL: "Operasional",
  KONTEN: "Konten & Pertumbuhan",
  KEPATUHAN: "Kepatuhan",
};

export default function BackofficeLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  const pathname = usePathname();
  const [collapsed, setCollapsed] = useState(false);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [paletteQuery, setPaletteQuery] = useState("");
  const [paletteActive, setPaletteActive] = useState(0);
  const paletteInputRef = useRef<InputRef>(null);

  const navigation = [
    {
      name: "Command Center",
      href: "/backoffice",
      icon: LayoutDashboard,
      group: "OPERASIONAL",
    },
    {
      name: "KYC Reviews",
      href: "/backoffice/kyc",
      icon: Users,
      group: "OPERASIONAL",
    },
    {
      name: "Fraud Monitoring",
      href: "/backoffice/fraud",
      icon: AlertTriangle,
      group: "OPERASIONAL",
    },
    {
      name: "Customer Service",
      href: "/backoffice/customers",
      icon: Headphones,
      group: "OPERASIONAL",
    },
    {
      name: "CMS Content",
      href: "/backoffice/cms",
      icon: FileText,
      group: "KONTEN",
    },
    {
      name: "Compliance Audit",
      href: "/backoffice/compliance",
      icon: ClipboardCheck,
      group: "KEPATUHAN",
    },
    {
      name: "Campaigns",
      href: "/backoffice/campaigns",
      icon: Gift,
      group: "KONTEN",
    },
    {
      name: "FX Rates",
      href: "/backoffice/fx-rates",
      icon: TrendingUp,
      group: "KEPATUHAN",
    },
    {
      name: "Legal",
      href: "/backoffice/legal",
      icon: FileText,
      group: "KEPATUHAN",
    },
    {
      name: "Legal Privacy",
      href: "/backoffice/legal/privacy",
      icon: Lock,
      group: "KEPATUHAN",
    },
    {
      name: "Partners",
      href: "/backoffice/partners",
      icon: Store,
      group: "KONTEN",
    },
  ];

  // Match the MobileNav convention: segment-aware matching picks the longest
  // href among matches so /backoffice/legal/privacy highlights Legal Privacy
  // instead of its Legal parent.
  const activeNav = navigation
    .filter(
      (item) =>
        pathname === item.href ||
        (item.href !== "/backoffice" && pathname.startsWith(`${item.href}/`)),
    )
    .reduce<(typeof navigation)[number] | undefined>(
      (best, item) =>
        !best || item.href.length > best.href.length ? item : best,
      undefined,
    );
  const selectedKey = activeNav?.href ?? "/backoffice";

  const openPalette = () => {
    setPaletteQuery("");
    setPaletteActive(0);
    setPaletteOpen(true);
  };
  const closePalette = () => setPaletteOpen(false);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setPaletteQuery("");
        setPaletteActive(0);
        setPaletteOpen((open) => !open);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const paletteItems = navigation.filter((item) => {
    const query = paletteQuery.trim().toLowerCase();
    if (!query) return true;
    return (
      item.name.toLowerCase().includes(query) ||
      (GROUP_LABELS[item.group] ?? "").toLowerCase().includes(query)
    );
  });

  const handlePaletteKeys = (event: React.KeyboardEvent<HTMLInputElement>) => {
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setPaletteActive((index) => Math.min(index + 1, paletteItems.length - 1));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setPaletteActive((index) => Math.max(index - 1, 0));
    } else if (event.key === "Enter") {
      event.preventDefault();
      const target = paletteItems[paletteActive];
      if (target) document.getElementById(`backoffice-palette-${target.href}`)?.click();
    }
  };

  return (
    <Layout style={{ minHeight: "100vh" }}>
      <style>{`
        .payu-header { height: 72px !important; line-height: 72px !important; padding: 0 16px !important; }
        .payu-backoffice-content { padding: 16px 16px calc(96px + env(safe-area-inset-bottom, 0px)) !important; }
        .payu-backoffice-search { display: none !important; }
        .payu-backoffice-sider .ant-layout-sider-children,
        .payu-backoffice-sider .ant-menu {
          background: ${BRAND_PANEL_BG} !important;
          color: ${BRAND_PANEL_FG} !important;
        }
        .payu-backoffice-sider .ant-menu-item,
        .payu-backoffice-sider .ant-menu-item a,
        .payu-backoffice-sider .ant-menu-item .anticon {
          color: color-mix(in srgb, ${BRAND_PANEL_FG} 70%, ${BRAND_PANEL_BG}) !important;
        }
        .payu-backoffice-sider .ant-menu-item-group-title {
          color: color-mix(in srgb, ${BRAND_PANEL_FG} 70%, ${BRAND_PANEL_BG}) !important;
        }
        .payu-backoffice-sider .ant-menu-item:hover {
          background: color-mix(in srgb, ${BRAND_PANEL_FG} 8%, ${BRAND_PANEL_BG}) !important;
        }
        .payu-backoffice-sider .ant-menu-item:hover a,
        .payu-backoffice-sider .ant-menu-item:hover .anticon {
          color: ${BRAND_PANEL_FG} !important;
        }
        .payu-backoffice-sider .ant-menu-item-selected {
          background: ${LIME_ACCENT} !important;
        }
        .payu-backoffice-sider .ant-menu-item-selected a,
        .payu-backoffice-sider .ant-menu-item-selected .anticon {
          color: ${ON_LIME} !important;
          font-weight: 600;
        }
        .payu-backoffice-sider .ant-layout-sider-trigger {
          background: ${BRAND_PANEL_BG} !important;
          color: ${BRAND_PANEL_MUTED} !important;
          border-top: 1px solid color-mix(in srgb, ${BRAND_PANEL_FG} 12%, ${BRAND_PANEL_BG}) !important;
        }
        .payu-backoffice-search {
          border-radius: 9999px !important;
          height: 40px;
        }
        .payu-backoffice-search kbd {
          padding: 2px 6px;
          border-radius: 6px;
          border: 1px solid var(--ant-color-border-secondary);
          font-size: 11px;
          font-weight: 600;
          color: var(--ant-color-text-secondary);
          white-space: nowrap;
        }
        @media (min-width: 640px) {
          .payu-header { padding: 0 32px !important; }
          .payu-backoffice-content { padding: 32px 32px calc(96px + env(safe-area-inset-bottom, 0px)) !important; }
          .payu-backoffice-search { display: inline-flex !important; }
        }
        @media (min-width: 1024px) {
          .payu-backoffice-content { padding-bottom: 32px !important; }
        }
        @media (max-width: 991.98px) {
          .payu-backoffice-sider { display: none; }
        }
      `}</style>
      <Layout.Sider
        className="payu-backoffice-sider"
        collapsible
        collapsed={collapsed}
        onCollapse={setCollapsed}
        breakpoint="lg"
        width={320}
        style={{ background: BRAND_PANEL_BG, color: BRAND_PANEL_FG }}
      >
        <Flex vertical style={{ minHeight: "100%" }}>
          <Flex align="center" gap={12} style={{ padding: "24px 20px" }}>
            <Avatar
              shape="square"
              size={40}
              style={{
                background: LIME_ACCENT,
                color: ON_LIME,
                fontSize: 22,
                fontWeight: 700,
                flexShrink: 0,
              }}
            >
              U
            </Avatar>
            {!collapsed && (
              <>
                <Flex vertical style={{ minWidth: 0, lineHeight: 1.2 }}>
                  <Typography.Text
                    strong
                    style={{ margin: 0, fontSize: 22, letterSpacing: "-0.04em", color: ON_BRAND }}
                  >
                    PayU
                  </Typography.Text>
                  <Typography.Text
                    style={{
                      margin: 0,
                      fontSize: 12,
                      color: `color-mix(in srgb, ${BRAND_PANEL_FG} 70%, ${BRAND_PANEL_BG})`,
                    }}
                  >
                    Operations
                  </Typography.Text>
                </Flex>
                <Typography.Text
                  style={{
                    display: "inline-flex",
                    alignItems: "center",
                    height: 22,
                    padding: "0 8px",
                    marginLeft: "auto",
                    borderRadius: 9999,
                    background: `color-mix(in srgb, ${LIME_ACCENT} 16%, ${BRAND_PANEL_BG})`,
                    color: LIME_ACCENT,
                    fontSize: 12,
                    fontWeight: 700,
                    letterSpacing: "0.04em",
                  }}
                >
                  OP
                </Typography.Text>
              </>
            )}
          </Flex>
          <AntMenu
            mode="inline"
            selectedKeys={[selectedKey]}
            style={{ borderInlineEnd: "none" }}
            items={GROUP_ORDER.flatMap((group) => {
              const items = navigation.filter((n) => n.group === group);
              if (items.length === 0) return [];
              return [
                {
                  key: `group-${group}`,
                  type: "group" as const,
                  label: collapsed ? undefined : GROUP_LABELS[group] ?? group,
                  children: items.map((item) => ({
                    key: item.href,
                    icon: <item.icon style={{ fontSize: 20 }} />,
                    label: <Link href={item.href}>{item.name}</Link>,
                  })),
                },
              ];
            })}
          />
          <Flex
            vertical
            gap={12}
            style={{
              marginTop: "auto",
              padding: "16px 20px 24px",
              borderTop: `1px solid color-mix(in srgb, ${BRAND_PANEL_FG} 12%, ${BRAND_PANEL_BG})`,
            }}
          >
            <Link
              href="/"
              style={{
                display: "flex",
                alignItems: "center",
                gap: 8,
                color: `color-mix(in srgb, ${BRAND_PANEL_FG} 70%, ${BRAND_PANEL_BG})`,
                fontSize: 14,
              }}
            >
              <Globe aria-hidden="true" style={{ fontSize: 18 }} />
              {!collapsed && <span>Lihat situs utama</span>}
            </Link>
            <Flex align="center" gap={8}>
              <Avatar
                size={32}
                style={{
                  background: LIME_ACCENT,
                  color: ON_LIME,
                  fontSize: 12,
                  fontWeight: 700,
                }}
              >
                OP
              </Avatar>
              {!collapsed && (
                <Flex vertical style={{ minWidth: 0, lineHeight: 1.4 }}>
                  <Typography.Text
                    strong
                    style={{
                      margin: 0,
                      fontSize: 13,
                      color: ON_BRAND,
                      whiteSpace: "nowrap",
                      overflow: "hidden",
                      textOverflow: "ellipsis",
                    }}
                  >
                    Operator 12
                  </Typography.Text>
                  <Typography.Text
                    type="secondary"
                    style={{
                      margin: 0,
                      fontSize: 12,
                      color: `color-mix(in srgb, ${BRAND_PANEL_FG} 70%, ${BRAND_PANEL_BG})`,
                    }}
                  >
                    Super admin
                  </Typography.Text>
                </Flex>
              )}
            </Flex>
          </Flex>
        </Flex>
      </Layout.Sider>

      <Layout>
        <Layout.Header
          className="payu-header"
          style={{
            background: "var(--ant-color-bg-container)",
            padding: "0 16px",
            borderBottom: "1px solid var(--ant-color-border-secondary)",
          }}
        >
          <Flex
            align="center"
            justify="space-between"
            wrap
            gap={16}
            style={{ height: "100%" }}
          >
            <Flex align="center" gap={16}>
              <Button
                type="text"
                onClick={() => setCollapsed((c) => !c)}
                icon={<Menu style={{ fontSize: 24 }} />}
                aria-label="Buka menu"
              />
              <Space
                orientation="vertical"
                size={2}
                style={{ lineHeight: 1.3, minWidth: 0 }}
              >
                <Typography.Text
                  strong
                  style={{
                    margin: 0,
                    fontSize: 18,
                    whiteSpace: "nowrap",
                    overflow: "hidden",
                    textOverflow: "ellipsis",
                  }}
                >
                  {activeNav?.name ?? "Command Center"}
                </Typography.Text>
                <Typography.Text
                  type="secondary"
                  style={{ fontSize: 12, whiteSpace: "nowrap" }}
                >
                  PayU Operations · Production
                </Typography.Text>
              </Space>
            </Flex>

            <Flex align="center" gap={16}>
              <Input
                aria-label="Cari halaman admin..."
                placeholder="Cari halaman admin..."
                className="payu-backoffice-search"
                readOnly
                value=""
                onFocus={openPalette}
                onClick={openPalette}
                prefix={
                  <Search
                    style={{
                      fontSize: 16,
                      color: "var(--ant-color-text-secondary)",
                    }}
                  />
                }
                suffix={
                  <kbd
                    style={{
                      padding: "2px 6px",
                      borderRadius: 6,
                      border: "1px solid var(--ant-color-border-secondary)",
                      fontSize: 12,
                      fontWeight: 600,
                      color: "var(--ant-color-text-secondary)",
                      whiteSpace: "nowrap",
                    }}
                  >
                    ⌘K
                  </kbd>
                }
                style={{ width: "100%", maxWidth: 320, minWidth: 200 }}
              />
              <ThemeToggle />
              <Button
                type="text"
                href={createLocaleHref("/notifications")}
                icon={
                  <Bell
                    style={{
                      fontSize: 20,
                      color: "var(--ant-color-text-secondary)",
                    }}
                  />
                }
                aria-label="Notifikasi"
              />
              <Avatar
                size={36}
                aria-hidden="true"
                style={{
                  background: BRAND_PANEL_BG,
                  color: LIME_ACCENT,
                  fontSize: 12,
                  fontWeight: 700,
                }}
              >
                OP
              </Avatar>
            </Flex>
          </Flex>
        </Layout.Header>

        <Layout.Content
          id="main-content"
          className="payu-backoffice-content"
          style={{
            overflowY: "auto",
            // Fixed bottom bar covers content: keep focused elements scrollable clear of it (WCAG 2.4.11).
            scrollPaddingBottom: "calc(96px + env(safe-area-inset-bottom, 0px))",
            background: "var(--ant-color-bg-layout)",
          }}
        >
          {children}
        </Layout.Content>
      </Layout>
      <Modal
        open={paletteOpen}
        onCancel={closePalette}
        footer={null}
        title="Navigasi cepat"
        centered
        width={560}
        styles={{ body: { padding: 0 } }}
        afterOpenChange={(open) => {
          if (open) paletteInputRef.current?.focus();
        }}
      >
        <div style={{ padding: "16px 16px 8px" }}>
          <Input
            ref={paletteInputRef}
            autoFocus
            aria-label="Cari halaman admin..."
            placeholder="Cari halaman admin..."
            prefix={<Search style={{ fontSize: 16 }} />}
            value={paletteQuery}
            onChange={(event) => {
              setPaletteQuery(event.target.value);
              setPaletteActive(0);
            }}
            onKeyDown={handlePaletteKeys}
          />
        </div>
        <div
          role="listbox"
          aria-label="Halaman admin"
          style={{ maxHeight: 360, overflowY: "auto", padding: "4px 8px 12px" }}
        >
          {paletteItems.length === 0 ? (
            <Typography.Text type="secondary" style={{ display: "block", padding: 12 }}>
              Tidak ada halaman yang cocok
            </Typography.Text>
          ) : (
            paletteItems.map((item, index) => {
              const active = index === paletteActive;
              return (
                <Link
                  key={item.href}
                  id={`backoffice-palette-${item.href}`}
                  href={item.href}
                  role="option"
                  aria-selected={active}
                  onMouseEnter={() => setPaletteActive(index)}
                  onClick={closePalette}
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: 12,
                    minHeight: 44,
                    padding: "8px 12px",
                    borderRadius: 12,
                    background: active ? "var(--ant-color-primary-bg)" : "transparent",
                    color: active ? "var(--ant-color-primary-text)" : "var(--ant-color-text)",
                    fontWeight: active ? 600 : 400,
                  }}
                >
                  <item.icon aria-hidden="true" style={{ fontSize: 18 }} />
                  <span style={{ flex: 1 }}>{item.name}</span>
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    {GROUP_LABELS[item.group] ?? item.group}
                  </Typography.Text>
                </Link>
              );
            })
          )}
        </div>
      </Modal>
      <MobileNav
        items={[
          { href: "/backoffice", icon: LayoutDashboard, label: "Command" },
          { href: "/backoffice/kyc", icon: Users, label: "KYC" },
          { href: "/backoffice/fraud", icon: AlertTriangle, label: "Fraud" },
          { href: "/backoffice/customers", icon: Headphones, label: "CS" },
        ]}
      />
    </Layout>
  );
}
