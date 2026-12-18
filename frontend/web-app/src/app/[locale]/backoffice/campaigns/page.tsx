"use client";

import React, { useState } from "react";
import { flushSync } from "react-dom";
import { useTranslations } from "next-intl";
import { withViewTransition } from "@/lib/motion";
import type { CSSProperties } from "react";
import {
  Plus,
  Search,
  Gift,
  Tag as TagIcon,
  Users,
  Calendar,
  BarChart3,
  Copy,
  CheckCircle2,
  Timer,
  BadgePercent,
} from "@/components/icons";
import {
  Alert,
  Button,
  Card,
  Col,
  Divider,
  Empty,
  Flex,
  Input,
  Modal,
  Form,
  Select,
  DatePicker,
  InputNumber,
  Progress,
  Row,
  Space,
  Table,
  Tag,
  Typography,
} from "antd";
import type { TableColumnsType } from "antd";
import type { Promotion, CreatePromotionRequest } from "@/services";
import { useActivePromotions, useCreatePromotion } from "@/hooks/useRewards";
import { notify } from "@/lib/notify";
import StatCards from "../_components/StatCards";
import PageHeader from "@/components/PageHeader";
import PanelTitle from "../_components/PanelTitle";

const labelStyle: CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  color: "var(--ant-color-text-secondary)",
  textTransform: "uppercase",
  letterSpacing: "0.1em",
};

export default function CampaignsPage() {
  const t = useTranslations("backoffice");
  const [searchTerm, setSearchTerm] = useState("");
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [form] = Form.useForm();
  const { data: campaigns, isLoading, error, refetch } = useActivePromotions();
  const createPromotion = useCreatePromotion();
  const filteredCampaigns = (campaigns ?? []).filter((cmp) =>
    cmp.name.toLowerCase().includes(searchTerm.toLowerCase()),
  );

  const handleCopy = async (cmp: Promotion) => {
    const summary = `Campaign: ${cmp.name}\nID: ${cmp.id}\nType: ${cmp.type}\nValue: ${cmp.value}\nStatus: ${cmp.status}\nClaims: ${cmp.currentClaims}/${cmp.maxClaims ?? "∞"}\nPeriod: ${new Date(cmp.startDate).toLocaleDateString("id-ID")} - ${new Date(cmp.endDate).toLocaleDateString("id-ID")}`;
    try {
      await navigator.clipboard.writeText(summary);
    } catch {
      // clipboard unavailable: summary still shown elsewhere; no-op
    }
    setCopiedId(cmp.id);
    window.setTimeout(
      () => setCopiedId((current) => (current === cmp.id ? null : current)),
      1800,
    );
    notify.success("Ringkasan kampanye disalin ke clipboard");
  };

  const handleCreate = async (values: CreatePromotionRequest) => {
    try {
      await createPromotion.mutateAsync(values);
      withViewTransition(() =>
        flushSync(() => {
          setIsModalOpen(false);
          form.resetFields();
        }),
      );
    } catch {
      // Inline alert shows the failure; keep the modal open for retry.
    }
  };

  const columns: TableColumnsType<Promotion> = [
    {
      key: "name",
      title: "Kampanye",
      render: (_, cmp) => (
        <Space orientation="vertical" size={4}>
          <Typography.Text strong style={{ fontSize: 14 }}>
            {cmp.name}
          </Typography.Text>
          <Typography.Text type="secondary" strong style={labelStyle}>
            {cmp.id}
          </Typography.Text>
          <Space size={8}>
            <Calendar
              style={{ fontSize: 12, color: "var(--ant-color-text-secondary)" }}
            />
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {new Date(cmp.startDate).toLocaleDateString("id-ID")} -{" "}
              {new Date(cmp.endDate).toLocaleDateString("id-ID")}
            </Typography.Text>
          </Space>
        </Space>
      ),
    },
    {
      key: "type",
      title: "Tipe",
      render: (_, cmp) => (
        <Space>
          {campaignTypeIcon(cmp.type)}
          <Typography.Text strong style={labelStyle}>
            {cmp.type.replace("_", " ")}
          </Typography.Text>
        </Space>
      ),
    },
    {
      key: "status",
      title: "Status",
      render: (_, cmp) => campaignStatusBadge(cmp.status),
    },
    {
      key: "claims",
      title: "Reward terkirim",
      render: (_, cmp) => (
        <Typography.Text strong style={{ fontSize: 12 }}>
          {cmp.currentClaims.toLocaleString("id-ID")}
        </Typography.Text>
      ),
    },
    {
      key: "reward",
      title: "Nilai reward / kuota",
      render: (_, cmp) => (
        <Space orientation="vertical" size={8} style={{ minWidth: 128 }}>
          <Flex align="center" justify="space-between">
            <Typography.Text
              strong
              style={{ fontSize: 12, color: "var(--ant-color-primary-text)" }}
            >
              {cmp.value}
            </Typography.Text>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              / {cmp.maxClaims ?? "∞"} klaim
            </Typography.Text>
          </Flex>
          <Progress
            className="payu-goal-progress"
            percent={
              cmp.maxClaims
                ? Math.min(100, (cmp.currentClaims / cmp.maxClaims) * 100)
                : 0
            }
            showInfo={false}
            size="small"
          />
        </Space>
      ),
    },
    {
      key: "actions",
      title: "Aksi",
      align: "right",
      render: (_, cmp) => (
        <Flex align="center" justify="flex-end" gap={8}>
          <Button
            type="text"
            icon={
              copiedId === cmp.id ? (
                <CheckCircle2
                  className="animate-seal-lock"
                  style={{ fontSize: 16 }}
                />
              ) : (
                <Copy style={{ fontSize: 16 }} />
              )
            }
            aria-label={
              copiedId === cmp.id
                ? 'Ringkasan kampanye disalin'
                : `Salin kampanye ${cmp.name}`
            }
            onClick={() => handleCopy(cmp)}
          />
        </Flex>
      ),
    },
  ];

  return (
    <Space orientation="vertical" size={24} style={{ width: "100%" }}>
      <PageHeader
        title="Campaigns"
        subtitle="Rencanakan, jalankan, dan ukur kampanye."
        actions={
          <Button
            type="primary"
            icon={<Plus style={{ fontSize: 16 }} />}
            onClick={() => {
              if (createPromotion.isError) createPromotion.reset();
              setIsModalOpen(true);
            }}
          >
            Kampanye baru
          </Button>
        }
      />
      <StatCards
        stats={[
          {
            label: "Total kampanye",
            value: isLoading ? "…" : String(campaigns?.length ?? 0),
            icon: Gift,
          },
          {
            label: "Reward terkirim",
            value: isLoading
              ? "…"
              : String(
                  (campaigns ?? []).reduce(
                    (s, c) => s + (c.currentClaims ?? 0),
                    0,
                  ),
                ),
            icon: CheckCircle2,
          },
          {
            label: "Kampanye aktif",
            value: isLoading
              ? "…"
              : String(
                  (campaigns ?? []).filter((c) => c.status === "ACTIVE").length,
                ),
            icon: Timer,
          },
          {
            label: "Kampanye draf",
            value: isLoading
              ? "…"
              : String(
                  (campaigns ?? []).filter((c) => c.status === "DRAFT").length,
                ),
            icon: BarChart3,
          },
        ]}
      />

      <Card style={{ borderRadius: 24 }}>
        <Flex gap={16} wrap align="center" justify="space-between">
          <Input
            aria-label="Cari kampanye"
            placeholder="Cari kampanye..."
            prefix={
              <Search
                style={{
                  fontSize: 16,
                  color: "var(--ant-color-text-secondary)",
                }}
              />
            }
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            style={{ flex: 1, minWidth: 200, maxWidth: 384 }}
          />
        </Flex>
      </Card>
      <Row gutter={[16, 16]}>
        <Col xs={24} xl={16}>
          <Card
            title={<PanelTitle title={t("campaigns.performanceTitle")} subtitle={t("campaigns.dailyReachTitle")} />}
            style={{ borderRadius: 24, height: "100%" }}
          >
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={t("campaigns.reachEmpty")}
            />
          </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card
            title={<PanelTitle title={t("campaigns.channel")} />}
            style={{ borderRadius: 24, height: "100%" }}
          >
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={t("campaigns.channelDistributionEmpty")}
            />
          </Card>
        </Col>
      </Row>

      <Card
        title={<PanelTitle title="Semua kampanye" subtitle="Filter dan kelola kampanye aktif" />}
        style={{ borderRadius: 24 }}
        styles={{ body: { padding: 0, overflow: "hidden" } }}
      >
        {error ? (
          <Alert
            type="error"
            showIcon
            data-testid="campaigns-error"
            title="Gagal memuat kampanye"
            action={
              <Button size="small" onClick={() => refetch()}>
                Coba lagi
              </Button>
            }
            style={{ margin: 24 }}
          />
        ) : (
          <Table<Promotion>
            scroll={{ x: "max-content" }}
            columns={columns}
            dataSource={filteredCampaigns}
            rowKey="id"
            rowClassName={() => "payu-participant-row"}
            pagination={false}
            loading={isLoading}
            locale={{ emptyText: "Tidak ada kampanye ditemukan" }}
          />
        )}
        <Divider style={{ margin: 0 }} />
        <Flex
          align="center"
          justify="space-between"
          wrap
          gap={16}
          style={{ padding: 24 }}
        >
          <p
            style={{
              margin: 0,
              fontSize: 12,
              fontWeight: 600,
              color: "var(--ant-color-text-secondary)",
              textTransform: "uppercase",
              letterSpacing: "0.1em",
            }}
          >
            Menampilkan{" "}
            <span style={{ color: "var(--ant-color-text)" }}>
              {filteredCampaigns.length}
            </span>{" "}
            kampanye
          </p>
        </Flex>
      </Card>

      <Modal
        title="Kampanye baru"
        open={isModalOpen}
        onCancel={() => {
          createPromotion.reset();
          setIsModalOpen(false);
          form.resetFields();
        }}
        onOk={() => form.submit()}
        confirmLoading={createPromotion.isPending}
        okText="Buat"
        cancelText="Batal"
      >
        {createPromotion.isError && (
          <Alert
            type="error"
            showIcon
            title="Gagal membuat kampanye. Coba lagi."
            style={{ marginBottom: 16 }}
          />
        )}
        <Form
          form={form}
          layout="vertical"
          onFinish={handleCreate}
          initialValues={{ type: "CASHBACK", value: 0 }}
        >
          <Form.Item
            name="name"
            label="Nama kampanye"
            rules={[{ required: true, message: "Nama kampanye wajib diisi" }]}
          >
            <Input placeholder="Masukkan nama kampanye" />
          </Form.Item>
          <Form.Item
            name="description"
            label="Deskripsi"
            rules={[{ required: true, message: "Deskripsi wajib diisi" }]}
          >
            <Input.TextArea rows={3} placeholder="Masukkan deskripsi kampanye" />
          </Form.Item>
          <Form.Item
            name="type"
            label="Tipe"
            rules={[{ required: true, message: "Tipe wajib dipilih" }]}
          >
            <Select
              options={[
                { value: "CASHBACK", label: "Cashback" },
                { value: "VOUCHER", label: "Voucher" },
                { value: "DISCOUNT", label: "Diskon" },
                { value: "LOYALTY_POINTS", label: "Poin loyalitas" },
                { value: "REFERRAL_BONUS", label: "Bonus referral" },
              ]}
            />
          </Form.Item>
          <Form.Item
            name="value"
            label="Nilai"
            rules={[{ required: true, message: "Nilai wajib diisi" }]}
          >
            <InputNumber min={0} style={{ width: "100%" }} />
          </Form.Item>
          <Form.Item
            name="startDate"
            label="Tanggal mulai"
            rules={[{ required: true, message: "Tanggal mulai wajib diisi" }]}
          >
            <DatePicker style={{ width: "100%" }} />
          </Form.Item>
          <Form.Item
            name="endDate"
            label="Tanggal selesai"
            rules={[{ required: true, message: "Tanggal selesai wajib diisi" }]}
          >
            <DatePicker style={{ width: "100%" }} />
          </Form.Item>
          <Form.Item name="maxClaims" label="Kuota klaim (opsional)">
            <InputNumber min={1} style={{ width: "100%" }} />
          </Form.Item>
        </Form>
      </Modal>
    </Space>
  );
}

function campaignStatusBadge(status: string) {
  switch (status) {
    case "ACTIVE":
      return <Tag color="green">Aktif</Tag>;
    case "PAUSED":
      return <Tag color="gold">Dijeda</Tag>;
    case "DRAFT":
      return <Tag>DRAFT</Tag>;
    default:
      return <Tag>{status}</Tag>;
  }
}

function campaignTypeIcon(type: string) {
  switch (type) {
    case "CASHBACK":
      return (
        <BadgePercent
          style={{ fontSize: 16, color: "var(--ant-color-primary-text)" }}
        />
      );
    case "SIGNUP_BONUS":
      return <Gift style={{ fontSize: 16 }} />;
    case "REFERRAL":
      return (
        <Users style={{ fontSize: 16, color: "var(--ant-color-primary-text)" }} />
      );
    default:
      return (
        <TagIcon
          style={{ fontSize: 16, color: "var(--ant-color-text-secondary)" }}
        />
      );
  }
}
