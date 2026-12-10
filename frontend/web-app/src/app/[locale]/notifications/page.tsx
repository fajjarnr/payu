"use client";

import React, { useState } from "react";
import { useTranslations } from "next-intl";
import {
  Search,
  Trash2,
  Clock,
  MessageSquare,
  Gift,
  ShieldAlert,
} from "@/components/icons";
import {
  Button,
  Input,
  Tag,
  Card,
  Space,
  Row,
  Col,
  Typography,
  Empty,
  Avatar,
  Segmented,
  theme,
} from "antd";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import { useNotifications, useMarkNotificationRead } from "@/hooks";
import { useAuthStore } from "@/stores/authStore";
import { notify as toast } from "@/lib/notify";
import { SkipLink } from "@/lib/a11y";

const { Text } = Typography;

const metaCaps: React.CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  letterSpacing: "0.08em",
  textTransform: "uppercase",
};

export default function NotificationsPage() {
  const t = useTranslations("notifications");
  const { token } = theme.useToken();
  const { user } = useAuthStore();
  const userId = user?.id ?? "";
  const [searchTerm, setSearchTerm] = useState("");
  const [filter, setFilter] = useState("ALL");
  // No delete endpoint exists on notification-service; hide locally and let the
  // next refetch restore the server truth.
  const [hidden, setHidden] = useState<string[]>([]);
  const { data: notificationsData } = useNotifications(userId);
  const markRead = useMarkNotificationRead();

  const rawNotifications = Array.isArray(notificationsData)
    ? notificationsData
    : [];
  // BUG-CROSS-032: Map backend field names (body/sentAt) to frontend display fields (content/timestamp)
  const notifications = rawNotifications.map((n) => ({
    id: n.id,
    title: n.title ?? "",
    content: n.body ?? "",
    type: n.channel ?? "IN_APP",
    read: !!n.readAt,
    timestamp: n.sentAt ?? n.createdAt ?? "",
  }));

  const filteredNotifs = notifications.filter(
    (n: {
      id: string;
      title: string;
      content: string;
      type: string;
      read: boolean;
    }) => {
      if (hidden.includes(n.id)) return false;
      const matchesSearch =
        n.title.toLowerCase().includes(searchTerm.toLowerCase()) ||
        n.content.toLowerCase().includes(searchTerm.toLowerCase());
      const matchesFilter =
        filter === "ALL" ||
        n.type === filter ||
        (filter === "UNREAD" && !n.read);
      return matchesSearch && matchesFilter;
    },
  );

  const unreadCount = notifications.filter(
    (n) => !n.read && !hidden.includes(n.id),
  ).length;

  const handleMarkAllRead = () => {
    notifications.filter((n) => !n.read).forEach((n) => markRead.mutate(n.id));
    toast.success(t("allMarkedRead"));
  };

  const removeNotification = (id: string) => setHidden((prev) => [...prev, id]);

  const handleClearAll = () => {
    setHidden((prev) => [...prev, ...filteredNotifs.map((n) => n.id)]);
    toast.info(t("historyCleared"));
  };

  const getIcon = (type: string) => {
    switch (type) {
      case "PROMO":
        return (
          <Gift
            style={{ width: 20, height: 20, color: token.colorPrimaryText }}
          />
        );
      case "ALERT":
        return (
          <ShieldAlert
            style={{ width: 20, height: 20, color: token.colorError }}
          />
        );
      case "SECURITY":
        return (
          <Clock
            style={{ width: 20, height: 20, color: token.colorWarning }}
          />
        );
      default:
        return (
          <MessageSquare
            style={{ width: 20, height: 20, color: token.colorPrimaryText }}
          />
        );
    }
  };

  return (
    <DashboardLayout>
      <SkipLink />
      <PageHeader
        title={t("title")}
        subtitle={t("subtitle")}
        actions={
          <Space size={8} wrap>
            <Button type="text" onClick={handleMarkAllRead} style={metaCaps}>
              {t("markAllRead")}
            </Button>
            <Button
              type="text"
              danger
              onClick={handleClearAll}
              style={metaCaps}
            >
              {t("clearAll")}
            </Button>
          </Space>
        }
      />

      <Card styles={{ body: { padding: 0 } }}>
        {/* Toolbar */}
        <Row
          gutter={[12, 12]}
          align="middle"
          style={{
            padding: 20,
            borderBottom: `1px solid ${token.colorBorderSecondary}`,
          }}
        >
          <Col flex="auto" style={{ minWidth: 200 }}>
            <Input
              aria-label={t("searchLabel")}
              placeholder={t("searchPlaceholder")}
              prefix={
                <Search
                  style={{
                    width: 16,
                    height: 16,
                    color: token.colorTextSecondary,
                  }}
                />
              }
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
            />
          </Col>
          <Col>
            <Segmented
              value={filter}
              onChange={(value) => setFilter(value as string)}
              options={[
                { label: t("filterAll"), value: "ALL" },
                { label: t("filterUnread"), value: "UNREAD" },
                { label: t("filterPromo"), value: "PROMO" },
                { label: t("filterSecurity"), value: "SECURITY" },
              ]}
            />
          </Col>
          {unreadCount > 0 ? (
            <Col>
              <Tag
                style={{
                  marginInlineEnd: 0,
                  padding: "2px 10px",
                  borderRadius: 9999,
                  backgroundColor: token.colorPrimaryBg,
                  color: token.colorPrimaryText,
                  border: `1px solid ${token.colorPrimaryBorder}`,
                  fontWeight: 600,
                }}
              >
                {t("unreadCount", { count: unreadCount })}
              </Tag>
            </Col>
          ) : null}
        </Row>

        {/* Notifications feed */}
        {filteredNotifs.length === 0 ? (
          <div style={{ padding: 24 }}>
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={
                <Text type="secondary" style={metaCaps}>
                  {t("emptyState")}
                </Text>
              }
            />
          </div>
        ) : (
          <div role="list">
            {filteredNotifs.map((n) => (
              <div
                key={n.id}
                role="listitem"
                onClick={() => {
                  if (!n.read) markRead.mutate(n.id);
                }}
                style={{
                  display: "flex",
                  alignItems: "flex-start",
                  gap: 14,
                  padding: "18px 20px",
                  cursor: "pointer",
                  borderBottom: `1px solid ${token.colorBorderSecondary}`,
                  borderLeft: !n.read
                    ? `3px solid ${token.colorPrimary}`
                    : "3px solid transparent",
                }}
              >
                <Avatar
                  size={38}
                  shape="square"
                  style={{
                    flex: "none",
                    borderRadius: 12,
                    background: token.colorFillTertiary,
                    border: `1px solid ${token.colorBorderSecondary}`,
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                  }}
                >
                  {getIcon(n.type)}
                </Avatar>

                <div style={{ flex: 1, minWidth: 0 }}>
                  <Space size={10} align="center" wrap>
                    <Tag
                      variant="filled"
                      color="green"
                      style={{
                        ...metaCaps,
                        marginInlineEnd: 0,
                        padding: "0 8px",
                        border: `1px solid ${token.colorPrimaryBorder}`,
                        color: token.colorPrimaryText,
                      }}
                    >
                      {n.type}
                    </Tag>
                    <Text type="secondary" style={metaCaps}>
                      {new Date(n.timestamp).toLocaleTimeString([], {
                        hour: "2-digit",
                        minute: "2-digit",
                      })}
                    </Text>
                  </Space>
                  <div style={{ marginTop: 6 }}>
                    <Text
                      strong
                      style={{
                        display: "block",
                        fontSize: 16,
                        color: !n.read ? token.colorPrimaryText : undefined,
                      }}
                    >
                      {n.title}
                    </Text>
                    <Text
                      type="secondary"
                      style={{ fontSize: 14, lineHeight: 1.6 }}
                    >
                      {n.content}
                    </Text>
                  </div>
                </div>

                <Space size={4} align="center" style={{ flex: "none" }}>
                  <Button
                    type="link"
                    disabled={n.read}
                    onClick={(e) => {
                      e.stopPropagation();
                      markRead.mutate(n.id);
                    }}
                    style={{
                      ...metaCaps,
                      paddingInline: 4,
                      color: token.colorPrimaryText,
                    }}
                  >
                    {n.read ? t("alreadyRead") : t("markRead")}
                  </Button>
                  <Button
                    type="text"
                    shape="circle"
                    size="small"
                    onClick={(e) => {
                      e.stopPropagation();
                      removeNotification(n.id);
                      toast.success(t("notificationDeleted"));
                    }}
                    icon={<Trash2 style={{ width: 16, height: 16 }} />}
                    aria-label={t("deleteLabel")}
                  />
                </Space>
              </div>
            ))}
          </div>
        )}
      </Card>
    </DashboardLayout>
  );
}
