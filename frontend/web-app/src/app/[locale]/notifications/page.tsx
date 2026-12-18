"use client";

import React, { useEffect, useState } from "react";
import { flushSync } from "react-dom";
import { useTranslations } from "next-intl";
import { useAnimatedNumber, withViewTransition } from "@/lib/motion";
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
import { useNotificationStore } from "@/stores/notificationStore";
import { notify as toast } from "@/lib/notify";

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
  const [freshlyRead, setFreshlyRead] = useState<string | null>(null);
  const { data: notificationsData } = useNotifications(userId);
  const markRead = useMarkNotificationRead();
  const setUnreadCount = useNotificationStore((state) => state.setUnreadCount);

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
  const animatedUnread = Math.round(useAnimatedNumber(unreadCount));
  useEffect(() => {
    setUnreadCount(unreadCount);
  }, [unreadCount, setUnreadCount]);
  const switchFilter = (value: string) => {
    withViewTransition(() => flushSync(() => setFilter(value)));
  };

  const handleMarkAllRead = async () => {
    const unread = notifications.filter((n) => !n.read);
    if (unread.length === 0) return;
    const results = await Promise.allSettled(
      unread.map((notification) => markRead.mutateAsync(notification.id)),
    );
    if (results.some((result) => result.status === "rejected")) {
      toast.error(t("markAllReadFailed"));
    } else {
      toast.success(t("allMarkedRead"));
    }
  };

  const removeNotification = (id: string) => setHidden((prev) => [...prev, id]);

  const handleClearAll = () => {
    withViewTransition(() =>
      flushSync(() => {
        setHidden((prev) => [...prev, ...filteredNotifs.map((n) => n.id)]);
      }),
    );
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
      <PageHeader
        title={t("title")}
        subtitle={t("subtitle")}
        actions={
          <Space size={8} wrap>
            <Button size="small" onClick={handleMarkAllRead}>
              {t("markAllRead")}
            </Button>
            <Button size="small" danger onClick={handleClearAll}>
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
          <Col>
            <Segmented
              value={filter}
              onChange={(value) => switchFilter(value as string)}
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
                <span aria-hidden="true">
                  {t("unreadCount", { count: animatedUnread })}
                </span>
                <span className="sr-only">
                  {t("unreadCount", { count: unreadCount })}
                </span>
              </Tag>
            </Col>
          ) : null}
          <Col flex="auto" style={{ minWidth: 160 }}>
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
        </Row>

        {/* Notifications feed */}
        <div style={{ viewTransitionName: "notifications-feed" }}>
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
                className={freshlyRead === n.id ? "payu-row-settle" : undefined}
                onClick={() => {
                  if (!n.read) {
                    markRead.mutate(n.id, {
                      onError: () => toast.error(t("markReadFailed")),
                    });
                    setFreshlyRead(n.id);
                    window.setTimeout(
                      () =>
                        setFreshlyRead((current) =>
                          current === n.id ? null : current,
                        ),
                      1400,
                    );
                  }
                }}
                style={{
                  display: "flex",
                  alignItems: "flex-start",
                  gap: 14,
                  padding: "14px 20px",
                  cursor: "pointer",
                  borderBottom: `1px solid ${token.colorBorderSecondary}`,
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
                  <Text strong style={{ display: "block", fontSize: 14 }}>
                    {n.title}
                    {!n.read ? (
                      <span
                        aria-hidden="true"
                        style={{
                          display: "inline-block",
                          width: 6,
                          height: 6,
                          borderRadius: 9999,
                          backgroundColor: token.colorPrimary,
                          marginLeft: 8,
                          verticalAlign: "0.15em",
                        }}
                      />
                    ) : null}
                  </Text>
                  <Text
                    type="secondary"
                    style={{ display: "block", fontSize: 13, marginTop: 2 }}
                  >
                    {n.content}
                  </Text>
                </div>

                <div
                  style={{
                    flex: "none",
                    display: "flex",
                    flexDirection: "column",
                    alignItems: "flex-end",
                    gap: 4,
                  }}
                >
                  <Text
                    type="secondary"
                    style={{ fontSize: 12, whiteSpace: "nowrap" }}
                  >
                    {new Date(n.timestamp).toLocaleTimeString([], {
                      hour: "2-digit",
                      minute: "2-digit",
                    })}
                  </Text>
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
                </div>
              </div>
            ))}
          </div>
        )}
        </div>
      </Card>
    </DashboardLayout>
  );
}
