import React, { useEffect, useState } from "react";
import { flushSync } from "react-dom";
import { withViewTransition } from "@/lib/motion";
import {
  ArrowRightLeft,
  QrCode,
  Receipt,
  Wallet,
  CreditCard,
  Smartphone,
  Users,
} from "@/components/icons";
import { useTranslations } from "next-intl";
import { Button, Card, Empty, Row, Space, Typography } from "antd";
import { BRAND_PANEL_BG, LIME_ACCENT } from "@/theme/tokens";
import { Link } from "@/lib/navigation";
const { Title, Text } = Typography;

interface QuickAction {
  id: string;
  label: string;
  icon: React.ElementType;
  href: string;
  description?: string;
  ariaLabel: string;
}

interface QuickActionsProps {
  actions?: QuickAction[];
  maxActions?: number;
  className?: string;
  onReorder?: (actions: QuickAction[]) => void;
}

const defaultActions: QuickAction[] = [
  {
    id: "transfer",
    label: "Transfer",
    icon: ArrowRightLeft,
    href: "/transfer",
    description: "Kirim uang instan",
    ariaLabel: "Transfer uang ke akun lain",
  },
  {
    id: "qris",
    label: "QRIS",
    icon: QrCode,
    href: "/qris",
    description: "Scan QR untuk bayar",
    ariaLabel: "Pembayaran QRIS",
  },
  {
    id: "bills",
    label: "Tagihan",
    icon: Receipt,
    href: "/bills",
    description: "Bayar & isi ulang",
    ariaLabel: "Bayar tagihan dan isi ulang",
  },
  {
    id: "split-bill",
    label: "Split bill",
    icon: Users,
    href: "/split-bill",
    description: "Bagi tagihan otomatis",
    ariaLabel: "Bagi tagihan otomatis",
  },
  {
    id: "pockets",
    label: "Kantong",
    icon: Wallet,
    href: "/pockets",
    description: "Kelola kantong uang",
    ariaLabel: "Kelola kantong",
  },
  {
    id: "cards",
    label: "Kartu",
    icon: CreditCard,
    href: "/cards",
    description: "Kartu virtual",
    ariaLabel: "Kelola kartu virtual",
  },
  {
    id: "topup",
    label: "Isi Ulang",
    icon: Smartphone,
    href: "/bills?category=pulsa",
    description: "Isi pulsa & paket data",
    ariaLabel: "Isi ulang pulsa",
  },
];

const QUICK_ACTIONS_ORDER_KEY = "payu.quick-actions.order.v1";

function readStoredOrder(actions: QuickAction[], maxActions: number): QuickAction[] {
  const base = actions.slice(0, maxActions);
  if (typeof window === "undefined") return base;
  try {
    const parsed = JSON.parse(window.localStorage.getItem(QUICK_ACTIONS_ORDER_KEY) ?? "null");
    if (!Array.isArray(parsed) || parsed.length === 0) return base;
    const byId = new Map(base.map((action) => [action.id, action]));
    const ordered = parsed
      .filter((id): id is string => typeof id === "string")
      .map((id) => byId.get(id))
      .filter((action): action is QuickAction => Boolean(action));
    const seen = new Set(ordered.map((action) => action.id));
    return [...ordered, ...base.filter((action) => !seen.has(action.id))].slice(0, maxActions);
  } catch {
    return base;
  }
}

function writeStoredOrder(items: QuickAction[]) {
  try {
    window.localStorage.setItem(
      QUICK_ACTIONS_ORDER_KEY,
      JSON.stringify(items.map((action) => action.id)),
    );
  } catch {
    // Storage unavailable: keep the in-memory order.
  }
}

export default function QuickActions({
  actions = defaultActions,
  maxActions = 6,
  className = "",
  onReorder,
}: QuickActionsProps) {
  const t = useTranslations("dashboard");
  const [items, setItems] = useState(actions.slice(0, maxActions));
  const [isEditMode, setIsEditMode] = useState(false);

  useEffect(() => {
    const next = readStoredOrder(actions, maxActions);
    // Read saved order after mount so server and first client render match.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setItems((prev) =>
      prev.length === next.length && prev.every((item, index) => item.id === next[index].id)
        ? prev
        : next,
    );
  }, [actions, maxActions]);

  const moveItem = (id: string, dir: -1 | 1) => {
    const idx = items.findIndex((item) => item.id === id);
    const next = idx + dir;
    if (idx < 0 || next < 0 || next >= items.length) return;
    const newItems = [...items];
    [newItems[idx], newItems[next]] = [newItems[next], newItems[idx]];
    writeStoredOrder(newItems);
    withViewTransition(() => flushSync(() => setItems(newItems)));
    onReorder?.(newItems);
  };

  const toggleEditMode = () =>
    withViewTransition(() => flushSync(() => setIsEditMode((editing) => !editing)));

  return (
    <Card
      data-testid="quick-actions-card"
      role="region"
      aria-labelledby="quick-actions-title"
      style={{
        position: "relative",
        overflow: "hidden",
        background: "transparent",
        border: "none",
        boxShadow: "none",
      }}
      styles={{ body: { padding: 0 } }}
      className={className}
    >
      <Space orientation="vertical" size={24} style={{ width: "100%" }}>
        <Row justify="space-between" align="top">
          <div>
            <Title level={3} id="quick-actions-title" style={{ margin: 0 }}>
              {t("quickActionsTitle")}
            </Title>
            <Text type="secondary" style={{ fontSize: 13, display: "block", marginTop: 4 }}>
              {t("quickActionsSubtitle")}
            </Text>
          </div>

          <Space size={12} align="center">
            <Link
              href="/transactions"
              data-testid="quick-actions-view-all"
              className="payu-focus-ring"
              style={{ display: "inline-flex", alignItems: "center", minHeight: 44, fontSize: 13, fontWeight: 600 }}
            >
              {t("viewAll")}
            </Link>
          <Button
            type={isEditMode ? "primary" : "default"}
            size="small"
            data-testid="edit-quick-actions-button"
            onClick={toggleEditMode}
            aria-label={isEditMode ? t("doneEditingLabel") : t("editActionsLabel")}
            aria-pressed={isEditMode}
          >
            {isEditMode ? t("doneEditing") : t("editActions")}
          </Button>
          </Space>
        </Row>

        {/* Reorder hint in edit mode */}
        {isEditMode && (
          <Card className="animate-receipt-unfold" size="small" style={{ backgroundColor: "var(--ant-color-primary-bg)" }} role="status" aria-live="polite">
            <Space size={12}>
              <ArrowRightLeft style={{ width: 20, height: 20 }} aria-hidden="true" />
              <Text type="secondary" style={{ fontSize: 12 }}>
                {t("quickActionsDragHint")} - Gunakan tombol panah atau tombol
                naik/turun untuk mengatur ulang
              </Text>
            </Space>
          </Card>
        )}

        {/* Actions Grid */}
        {items.length === 0 ? (
          <Empty description={t("transferEmptyHint")} data-testid="quick-actions-empty" />
        ) : (
          <div
            style={{
              display: "grid",
              gridTemplateColumns:
                "repeat(auto-fit, minmax(min(100%, 150px), 1fr))",
              gap: 12,
              viewTransitionName: "quick-actions-grid",
            }}
          >
            {items.map((action, index) => (
              <QuickActionItem
                key={action.id}
                action={action}
                isEditMode={isEditMode}
                isFirst={index === 0}
                isLast={index === items.length - 1}
                onMoveUp={() => moveItem(action.id, -1)}
                onMoveDown={() => moveItem(action.id, 1)}
              />
            ))}
          </div>
        )}
      </Space>
    </Card>
  );
}

interface QuickActionItemProps {
  action: QuickAction;
  isEditMode: boolean;
  isFirst: boolean;
  isLast: boolean;
  onMoveUp: () => void;
  onMoveDown: () => void;
}
function QuickActionItem({
  action,
  isEditMode,
  isFirst,
  isLast,
  onMoveUp,
  onMoveDown,
}: QuickActionItemProps) {
  const Icon = action.icon;

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (!isEditMode) return;
    if (e.key === "ArrowUp" || e.key === "ArrowLeft") {
      e.preventDefault();
      onMoveUp();
    } else if (e.key === "ArrowDown" || e.key === "ArrowRight") {
      e.preventDefault();
      onMoveDown();
    }
  };

  return (
    <>
    <Space orientation="vertical" size={8} style={{ width: "100%" }}>
      <a
        className="payu-qa-tile payu-focus-ring"
        href={action.href}
        data-testid={`quick-action-${action.id}`}
        onKeyDown={handleKeyDown}
        aria-label={action.ariaLabel}
        style={{
          viewTransitionName: `quick-action-${action.id}`,
          position: "relative",
          display: "flex",
          flexDirection: "column",
          alignItems: "flex-start",
          gap: 14,
          textAlign: "left",
          padding: 16,
          minHeight: 128,
          borderRadius: 16,
          border: isEditMode
            ? "2px dashed var(--ant-color-primary-border)"
            : "1px solid var(--ant-color-border-secondary)",
          backgroundColor: isEditMode
            ? "var(--ant-color-fill-tertiary)"
            : "var(--ant-color-bg-container)",
          textDecoration: "none",
          transition: "border-color 0.2s, box-shadow 0.2s",
        }}
      >
        {isEditMode && (
          <div style={{ position: "absolute", top: 16, right: 16 }}>
            <ArrowRightLeft style={{ width: 20, height: 20, color: "var(--ant-color-text-tertiary)" }} aria-hidden="true" />
            <span className="sr-only">Gunakan tombol naik atau turun untuk mengatur ulang</span>
          </div>
        )}
        <div
          style={{
            width: 40,
            height: 40,
            borderRadius: 12,
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
            backgroundColor: BRAND_PANEL_BG,
            color: LIME_ACCENT,
          }}
        >
          <Icon style={{ width: 20, height: 20 }} aria-hidden="true" />
        </div>
        <Text strong style={{ fontSize: 14, display: "block" }}>
          {action.label}
        </Text>
        {action.description && (
          <Text type="secondary" style={{ fontSize: 12, display: "block", lineHeight: 1.35, maxWidth: "100%" }}>
            {action.description}
          </Text>
        )}
      </a>
      {isEditMode && (
        <Space size={8} style={{ width: "100%", justifyContent: "center" }}>
          <Button
            size="small"
            disabled={isFirst}
            onClick={onMoveUp}
            aria-label={`Pindahkan ${action.label} ke atas`}
            style={{ minWidth: 44, minHeight: 44 }}
          >
            Naik
          </Button>
          <Button
            size="small"
            disabled={isLast}
            onClick={onMoveDown}
            aria-label={`Pindahkan ${action.label} ke bawah`}
            style={{ minWidth: 44, minHeight: 44 }}
          >
            Turun
          </Button>
        </Space>
      )}
    </Space>
    </>
  );
}
