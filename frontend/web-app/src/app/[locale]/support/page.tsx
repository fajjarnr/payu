"use client";

import React, { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import SupportService from "@/services/SupportService";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import {
  MessageCircle,
  Mail,
  Search,
  ArrowRight,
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
import { useTickets, useCreateTicket } from "@/hooks";
import { notify as toast } from "@/lib/notify";
import { ON_BRAND, ON_LIME } from "@/theme/tokens";
import { useUIStore } from "@/stores";


const fieldLabelStyle: React.CSSProperties = {
  display: "block",
  marginBottom: 8,
  fontSize: 13,
  fontWeight: 500,
};

const FAQ_STYLE =
  ".support-faq summary{list-style:none;cursor:pointer;display:flex;justify-content:space-between;align-items:center;gap:16px;padding:16px 0;font-size:14px;font-weight:600}" +
  ".support-faq summary::-webkit-details-marker{display:none}" +
  ".support-faq summary::after{content:'+';font-size:18px;line-height:1}" +
  ".support-faq[open] summary::after{transform:rotate(45deg)}";

export default function SupportPage() {
  const t = useTranslations("support");
  const { token } = theme.useToken();
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const [searchTerm, setSearchTerm] = useState("");

  const createTicket = useCreateTicket();
  const {
    data: tickets,
    isLoading: ticketsLoading,
    isError: ticketsError,
  } = useTickets();
  const [subject, setSubject] = useState("");
  const [message, setMessage] = useState("");

  const ticketStatusLabel: Record<string, string> = {
    OPEN: t("ticketStatus.OPEN"),
    IN_PROGRESS: t("ticketStatus.IN_PROGRESS"),
    WAITING_CUSTOMER: t("ticketStatus.WAITING_CUSTOMER"),
    RESOLVED: t("ticketStatus.RESOLVED"),
    CLOSED: t("ticketStatus.CLOSED"),
  };
  const openTicketCount = (tickets ?? []).filter((ticket) =>
    ["OPEN", "IN_PROGRESS", "WAITING_CUSTOMER"].includes(ticket.status),
  ).length;

  // The ticket form posts to the support-ticket endpoint; live chat and
  // phone have no backend or published number in this deployment, so the
  // quick cards point at this form and the support mailbox only.
  const handleSendMessage = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!subject.trim() || !message.trim()) return;
    createTicket.mutate(
      {
        subject: subject.trim(),
        description: message.trim(),
        category: "OTHER",
      },
      {
        onSuccess: () => {
          toast.success(t("messageSent"));
          setSubject("");
          setMessage("");
        },
        onError: () => toast.error(t("messageSendFailed")),
      },
    );
  };

  // FAQ content is served by support-service; the i18n strings are only a
  // fallback for when the endpoint returns nothing.
  const { data: apiFaqs } = useQuery({
    queryKey: ["support-faqs"],
    queryFn: () => SupportService.getFAQs(),
  });
  const faqs = (apiFaqs ?? []).map((f) => ({
    title: f.question,
    desc: f.answer,
  }));
  const visibleFaqs = faqs.filter(
    (faq) =>
      !searchTerm ||
      faq.title.toLowerCase().includes(searchTerm.toLowerCase()) ||
      faq.desc.toLowerCase().includes(searchTerm.toLowerCase()),
  );

  const quickIconStyle: React.CSSProperties = {
    width: 38,
    height: 38,
    flex: "none",
    borderRadius: 12,
    display: "grid",
    placeItems: "center",
    backgroundColor: token.colorPrimary,
    color: onPrimary,
  };

  return (
    <DashboardLayout>
      <SkipLink />
      <PageHeader
        title={t("title")}
        subtitle={t("subtitle")}
        actions={
          <Button
            size="small"
            href="/api/v1/health"
            target="_blank"
            rel="noreferrer"
          >
            {t("systemStatus")}
          </Button>
        }
      />

      <Space orientation="vertical" size={16} style={{ width: "100%" }}>
        {/* Search */}
        <Input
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

        {/* Quick cards: the ticket form below and the support mailbox */}
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12}>
            <a
              href="#kirim-pesan"
              style={{ display: "block", height: "100%", textDecoration: "none" }}
            >
              <Card hoverable style={{ height: "100%" }}>
                <Space orientation="vertical" size={12}>
                  <div aria-hidden="true" style={quickIconStyle}>
                    <MessageCircle style={{ fontSize: 19 }} />
                  </div>
                  <div>
                    <Typography.Text
                      strong
                      style={{ display: "block", fontSize: 14 }}
                    >
                      {t("liveChat")}
                    </Typography.Text>
                    <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                      {t("liveChatDesc")}
                    </Typography.Text>
                  </div>
                </Space>
              </Card>
            </a>
          </Col>
          <Col xs={24} sm={12}>
            <a
              href="mailto:support@payu.fajjjar.my.id"
              style={{ display: "block", height: "100%", textDecoration: "none" }}
            >
              <Card hoverable style={{ height: "100%" }}>
                <Space orientation="vertical" size={12}>
                  <div aria-hidden="true" style={quickIconStyle}>
                    <Mail style={{ fontSize: 19 }} />
                  </div>
                  <div>
                    <Typography.Text
                      strong
                      style={{ display: "block", fontSize: 14 }}
                    >
                      {t("email")}
                    </Typography.Text>
                    <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                      {t("emailDesc")}
                    </Typography.Text>
                  </div>
                </Space>
              </Card>
            </a>
          </Col>
        </Row>

        <Row gutter={[16, 16]}>
          {/* FAQs */}
          <Col xs={24} lg={14}>
            <Card
              title={
                <div>
                  <Typography.Title level={2} style={{ margin: 0, fontSize: 16 }}>
                    {t("faqs")}
                  </Typography.Title>
                  <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                    {t("faqsSub")}
                  </Typography.Text>
                </div>
              }
              style={{ height: "100%" }}
            >
              <style>{FAQ_STYLE}</style>
              {visibleFaqs.length === 0 ? (
                <Typography.Text type="secondary">
                  {t("noFaqs")}
                </Typography.Text>
              ) : (
                visibleFaqs.map((faq, i) => (
                  <details
                    key={i}
                    className="support-faq"
                    style={{
                      borderBottom:
                        i === visibleFaqs.length - 1
                          ? "none"
                          : `1px solid ${token.colorBorderSecondary}`,
                    }}
                  >
                    <summary>{faq.title}</summary>
                    <Typography.Text
                      type="secondary"
                      style={{
                        display: "block",
                        fontSize: 13,
                        paddingBottom: 16,
                        maxWidth: 560,
                      }}
                    >
                      {faq.desc}
                    </Typography.Text>
                  </details>
                ))
              )}
            </Card>
          </Col>

          <Col xs={24} lg={10}>
            <Space orientation="vertical" size={16} style={{ width: "100%" }}>
              {/* Active tickets */}
              <Card
                title={
                  <Typography.Title level={2} style={{ margin: 0, fontSize: 16 }}>
                    {t("activeTickets")}
                  </Typography.Title>
                }
                extra={
                  openTicketCount > 0 ? (
                    <Tag color="warning" style={{ marginInlineEnd: 0 }}>
                      {t("openTickets", { count: openTicketCount })}
                    </Tag>
                  ) : undefined
                }
              >
                {ticketsLoading ? (
                  <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                    {t("loadingTickets")}
                  </Typography.Text>
                ) : ticketsError || !tickets || tickets.length === 0 ? (
                  <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                    {ticketsError
                      ? t("ticketsUnavailable")
                      : t("noActiveTickets")}
                  </Typography.Text>
                ) : (
                  tickets.map((ticket, i) => (
                    <div
                      key={ticket.id}
                      style={{
                        display: "flex",
                        alignItems: "center",
                        gap: 12,
                        padding: "12px 0",
                        borderBottom:
                          i === tickets.length - 1
                            ? "none"
                            : `1px solid ${token.colorBorderSecondary}`,
                      }}
                    >
                      <div
                        aria-hidden="true"
                        style={{
                          ...quickIconStyle,
                          width: 38,
                          height: 38,
                          backgroundColor: token.colorPrimaryBg,
                          color: token.colorPrimaryText,
                          border: `1px solid ${token.colorPrimaryBorder}`,
                        }}
                      >
                        <MessageCircle style={{ fontSize: 18 }} />
                      </div>
                      <div style={{ minWidth: 0, flex: 1 }}>
                        <Typography.Text
                          strong
                          style={{ display: "block", fontSize: 14 }}
                        >
                          {ticket.subject}
                        </Typography.Text>
                        <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                          {ticketStatusLabel[ticket.status] ?? ticket.status}
                          {ticket.createdAt
                            ? ` · ${new Date(ticket.createdAt).toLocaleDateString("id-ID")}`
                            : ""}
                        </Typography.Text>
                      </div>
                    </div>
                  ))
                )}
              </Card>

              {/* Send a message */}
              <Card
                id="kirim-pesan"
                title={
                  <Typography.Title level={2} style={{ margin: 0, fontSize: 16 }}>
                    {t("sendMessage")}
                  </Typography.Title>
                }
              >
                <form
                  onSubmit={handleSendMessage}
                  style={{ display: "flex", flexDirection: "column", gap: 12 }}
                >
                  <div>
                    <label htmlFor="sp-sub" style={fieldLabelStyle}>
                      {t("subject")}
                    </label>
                    <Input
                      id="sp-sub"
                      placeholder={t("subjectPlaceholder")}
                      value={subject}
                      onChange={(e) => setSubject(e.target.value)}
                      required
                    />
                  </div>
                  <div>
                    <label htmlFor="sp-msg" style={fieldLabelStyle}>
                      {t("message")}
                    </label>
                    <Input.TextArea
                      id="sp-msg"
                      placeholder={t("messagePlaceholder")}
                      value={message}
                      onChange={(e) => setMessage(e.target.value)}
                      required
                      rows={4}
                    />
                  </div>
                  <Button
                    type="primary"
                    htmlType="submit"
                    loading={createTicket.isPending}
                    icon={<ArrowRight style={{ width: 16, height: 16 }} />}
                  >
                    {t("send")}
                  </Button>
                </form>
              </Card>
            </Space>
          </Col>
        </Row>
      </Space>
    </DashboardLayout>
  );
}
