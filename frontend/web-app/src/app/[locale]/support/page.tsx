"use client";

import React, { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import SupportService from "@/services/SupportService";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import {
  MessageCircle,
  Mail,
  ExternalLink,
  HelpCircle,
  Search,
  ChevronRight,
} from "@/components/icons";
import {
  Button,
  Card,
  Col,
  Input,
  Row,
  Space,
  Tag,
  theme,
  Typography,
} from "antd";
import { useTranslations } from "next-intl";
import { SkipLink } from "@/lib/a11y";
import { ON_PRIMARY } from "@/theme/tokens";

const metaCaps: React.CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  letterSpacing: "0.08em",
  textTransform: "uppercase",
};

export default function SupportPage() {
  const t = useTranslations("support");
  const { token } = theme.useToken();
  const [searchTerm, setSearchTerm] = useState("");

  // Live chat and phone have no backend or published number in this deployment;
  // the only support channels that actually exist are the ticket form (POST
  // /support/tickets) and the support mailbox published in the legal terms.
  const supportChannels = [
    {
      label: t("liveChat"),
      desc: t("liveChatDesc"),
      icon: MessageCircle,
      action: t("contactUs"),
      href: "/support/ticket",
      color: "primary",
    },
    {
      label: t("email"),
      desc: t("emailDesc"),
      icon: Mail,
      action: t("sendMessage"),
      href: "mailto:support@payu.fajjjar.my.id",
      color: "secondary",
    },
  ];

  // FAQ content is served by support-service; the i18n strings are only a
  // fallback for when the endpoint returns nothing.
  const { data: apiFaqs } = useQuery({
    queryKey: ["support-faqs"],
    queryFn: () => SupportService.getFAQs(),
  });
  const faqs = (apiFaqs ?? []).map((f) => ({
    title: f.question,
    desc: f.answer,
    icon: HelpCircle,
  }));
  const visibleFaqs = faqs.filter(
    (faq) =>
      !searchTerm ||
      faq.title.toLowerCase().includes(searchTerm.toLowerCase()) ||
      faq.desc.toLowerCase().includes(searchTerm.toLowerCase()),
  );

  const getChannelColor = (color: string) => {
    if (color === "primary") return token.colorPrimary;
    if (color === "secondary") return token.colorPrimaryHover;
    return token.colorPrimaryBg;
  };

  return (
    <DashboardLayout>
      <SkipLink />
      <PageHeader
        title={t("title")}
        subtitle={t("subtitle")}
        actions={
          <Button href="/api/v1/health" target="_blank" rel="noreferrer">
            {t("systemStatus")}
          </Button>
        }
      />

      <Space orientation="vertical" size={16} style={{ width: "100%" }}>
        {/* Search */}
        <Input
          size="large"
          allowClear
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
          prefix={
            <Search
              style={{ width: 18, height: 18, color: token.colorTextSecondary }}
            />
          }
          placeholder={t("searchPlaceholder")}
          aria-label={t("searchPlaceholder")}
          style={{ maxWidth: 560 }}
        />

        {/* Support Channels */}
        <Row gutter={[16, 16]}>
          {supportChannels.map((channel, i) => (
            <Col key={i} xs={24} sm={12} lg={8}>
              <Card style={{ height: "100%" }}>
                <Space orientation="vertical" size={16} style={{ width: "100%" }}>
                  <Space size={16} align="center">
                    <div
                      aria-hidden="true"
                      style={{
                        width: 48,
                        height: 48,
                        flex: "none",
                        borderRadius: token.borderRadiusLG,
                        display: "flex",
                        alignItems: "center",
                        justifyContent: "center",
                        backgroundColor: getChannelColor(channel.color),
                        color: ON_PRIMARY,
                      }}
                    >
                      <channel.icon style={{ fontSize: 24 }} />
                    </div>
                    <div style={{ minWidth: 0 }}>
                      <Typography.Text strong style={{ fontSize: 16, display: "block" }}>
                        {channel.label}
                      </Typography.Text>
                      <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                        {channel.desc}
                      </Typography.Text>
                    </div>
                  </Space>
                  <Button href={channel.href} block>
                    {channel.action}
                  </Button>
                </Space>
              </Card>
            </Col>
          ))}
        </Row>

        {/* FAQs */}
        <Card
          title={
            <div>
              <Typography.Title level={2} style={{ margin: 0, fontSize: 18 }}>
                {t("faqs")}
              </Typography.Title>
            </div>
          }
        >
          {visibleFaqs.length === 0 ? (
            <Typography.Text type="secondary">
              {t("noFaqs")}
            </Typography.Text>
          ) : (
            visibleFaqs.map((faq, i) => (
              <div
                key={i}
                style={{
                  display: "flex",
                  gap: 16,
                  padding: "16px 0",
                  borderBottom:
                    i === visibleFaqs.length - 1
                      ? "none"
                      : `1px solid ${token.colorBorderSecondary}`,
                }}
              >
                <div
                  aria-hidden="true"
                  style={{
                    width: 40,
                    height: 40,
                    flex: "none",
                    backgroundColor: token.colorPrimaryBg,
                    borderRadius: 12,
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                    border: `1px solid ${token.colorPrimaryBorder}`,
                  }}
                >
                  <faq.icon
                    style={{ fontSize: 20, color: token.colorPrimaryText }}
                  />
                </div>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <Space size={8} align="center">
                    <Typography.Text strong style={{ fontSize: 14 }}>
                      {faq.title}
                    </Typography.Text>
                    <ExternalLink
                      style={{ fontSize: 12, color: token.colorPrimaryText }}
                    />
                  </Space>
                  <Typography.Text
                    type="secondary"
                    style={{ display: "block", fontSize: 13, marginTop: 2 }}
                  >
                    {faq.desc}
                  </Typography.Text>
                </div>
              </div>
            ))
          )}
        </Card>

        {/* System Status */}
        <Card id="system-status">
          <Row align="middle" gutter={[16, 16]} justify="space-between">
            <Col xs={24} lg={16}>
              <Space orientation="vertical" size={12}>
                <Typography.Title level={2} style={{ marginBottom: 0, fontSize: 18 }}>
                  {t("systemIntegrity")}
                </Typography.Title>
                <Space size={8} wrap>
                  {["Gateway", "Backend", "Database", "Streaming"].map(
                    (svc, i) => (
                      <Tag
                        key={i}
                        style={{ marginInlineEnd: 0, borderRadius: 9999 }}
                      >
                        <Typography.Text strong style={metaCaps}>
                          {svc}: —
                        </Typography.Text>
                      </Tag>
                    ),
                  )}
                </Space>
                <Typography.Text type="secondary">
                  {t("systemStatusUnavailable")}
                </Typography.Text>
              </Space>
            </Col>
            <Col xs={24} lg={8}>
              <Button href="/api/v1/health" target="_blank" rel="noreferrer" block>
                {t("viewHealth")}
                <ChevronRight style={{ width: 16, height: 16, marginLeft: 6 }} />
              </Button>
            </Col>
          </Row>
        </Card>
      </Space>
    </DashboardLayout>
  );
}
