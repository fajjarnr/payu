"use client";

import React, { useState } from "react";
import { flushSync } from "react-dom";
import type { CSSProperties, ReactNode } from "react";
import { withViewTransition } from "@/lib/motion";
import {
  Store,
  Search,
  Plus,
  CheckCircle2,
  AlertCircle,
  Globe,
  ShieldCheck,
} from "@/components/icons";
import {
  Alert,
  Avatar,
  Button,
  Card,
  Divider,
  Flex,
  Input,
  Modal,
  Form,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from "antd";
import type { TableColumnsType } from "antd";
import { usePartners, useRegisterPartner } from "@/hooks";
import type { Partner } from "@/services";
import StatCards from "../_components/StatCards";
import PageHeader from "@/components/PageHeader";
import PanelTitle from "../_components/PanelTitle";

function highlightMatch(text: string, query: string): ReactNode {
  const term = query.trim();
  if (!term) return text;
  const index = text.toLowerCase().indexOf(term.toLowerCase());
  if (index < 0) return text;
  return (
    <>
      {text.slice(0, index)}
      <mark
        style={{
          background: "var(--ant-color-primary-bg)",
          color: "var(--ant-color-primary-text)",
          padding: 0,
        }}
      >
        {text.slice(index, index + term.length)}
      </mark>
      {text.slice(index + term.length)}
    </>
  );
}

const labelStyle: CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  color: "var(--ant-color-text-secondary)",
  textTransform: "uppercase",
  letterSpacing: "0.1em",
};

type PartnerRow = {
  id: number;
  name: string;
  type: string;
  status: "ACTIVE" | "UNDER_REVIEW";
  apiLevel: string;
  transactions: string;
  volume: string;
};

function toPartnerRow(partner: Partner): PartnerRow {
  return {
    id: partner.id,
    name: partner.name,
    type: partner.type,
    status: partner.active ? "ACTIVE" : "UNDER_REVIEW",
    apiLevel: partner.publicKey ? "SNAP BI Ready" : "Pending Setup",
    transactions: "--",
    volume: "N/A",
  };
}

export default function PartnersPage() {
  const [searchTerm, setSearchTerm] = useState("");
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [form] = Form.useForm();
  const {
    data: partnersData,
    isLoading,
    isError: partnersError,
  } = usePartners();
  const registerPartner = useRegisterPartner();

  const partners = (
    Array.isArray(partnersData) ? partnersData.map(toPartnerRow) : []
  ).filter((p) => {
    if (!searchTerm) return true;
    const term = searchTerm.toLowerCase();
    return (
      p.name?.toLowerCase().includes(term) ||
      String(p.id ?? "")
        .toLowerCase()
        .includes(term)
    );
  });

  const activeCount = partners.filter((p) => p.status === "ACTIVE").length;
  const pendingCount = partners.filter(
    (p) => p.status === "UNDER_REVIEW",
  ).length;

  const handleRegister = async (values: {
    name: string;
    email: string;
    type: string;
    phone: string;
  }) => {
    try {
      await registerPartner.mutateAsync(values);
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

  const columns: TableColumnsType<PartnerRow> = [
    {
      key: "org",
      title: "Mitra",
      render: (_, partner) => (
        <Flex align="center" gap={12}>
          <Avatar
            shape="square"
            size={40}
            style={{
              background: "var(--ant-color-fill-tertiary)",
              color: "var(--ant-color-text-secondary)",
            }}
            icon={<Store style={{ fontSize: 20 }} />}
          />
          <Space orientation="vertical" size={0}>
            <Typography.Text strong style={{ fontSize: 14 }}>
              {highlightMatch(partner.name, searchTerm)}
            </Typography.Text>
            <Typography.Text type="secondary" strong style={labelStyle}>
              {highlightMatch(String(partner.id), searchTerm)}
            </Typography.Text>
          </Space>
        </Flex>
      ),
    },
    {
      key: "type",
      title: "Kategori",
      render: (_, partner) => (
        <Typography.Text strong style={labelStyle}>
          {partner.type}
        </Typography.Text>
      ),
    },
    {
      key: "status",
      title: "Status",
      render: (_, partner) => partnerStatusBadge(partner.status),
    },
    {
      key: "api",
      title: "Integrasi API",
      render: (_, partner) => (
        <Tag color="blue" icon={<ShieldCheck style={{ fontSize: 12 }} />}>
          {partner.apiLevel}
        </Tag>
      ),
    },
    {
      key: "volume",
      title: "Volume",
      render: (_, partner) => (
        <Space orientation="vertical" size={0}>
          <Typography.Text strong style={{ fontSize: 12 }}>
            {partner.volume}
          </Typography.Text>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            {partner.transactions} transaksi
          </Typography.Text>
        </Space>
      ),
    },
  ];

  return (
    <Space orientation="vertical" size={24} style={{ width: "100%" }}>
      <PageHeader
        title="Partners"
        subtitle="Integrator, merchant, dan mitra pembiayaan."
        actions={
          <Button
            type="primary"
            icon={<Plus style={{ fontSize: 16 }} />}
            onClick={() => {
              if (registerPartner.isError) registerPartner.reset();
              setIsModalOpen(true);
            }}
          >
            Mitra baru
          </Button>
        }
      />
      <StatCards
        stats={[
          {
            label: "Total mitra",
            value: isLoading ? "…" : String(partners.length),
            icon: Store,
          },
          {
            label: "Mitra aktif",
            value: isLoading ? "…" : String(activeCount),
            icon: CheckCircle2,
          },
          {
            label: "Dalam review",
            value: isLoading ? "…" : String(pendingCount),
            icon: AlertCircle,
          },
          { label: "Volume SNAP BI", value: "-", icon: Globe },
        ]}
      />

      <Card>
        <Flex gap={16} wrap align="center" justify="space-between">
          <Input
            aria-label="Cari mitra berdasarkan nama atau ID"
            placeholder="Cari mitra berdasarkan nama atau ID..."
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

      <Card
        title={<PanelTitle title="Daftar mitra" subtitle="Dikelola oleh tim integrasi" />}
        styles={{ body: { padding: 0, overflow: "hidden" } }}
      >
        <div style={{ viewTransitionName: "partners-list" }}>
        <Table<PartnerRow>
          scroll={{ x: "max-content" }}
          columns={columns}
          dataSource={partners}
          rowKey="id"
          rowClassName={() => "payu-participant-row"}
          pagination={false}
          loading={isLoading}
          locale={{
            emptyText: partnersError
              ? "Akses ditolak: butuh role PARTNER_* atau ADMIN"
              : "Tidak ada mitra ditemukan",
          }}
        />
        </div>
        <Divider style={{ margin: 0 }} />
        <Flex
          align="center"
          justify="space-between"
          wrap
          gap={16}
          style={{ padding: 24 }}
        >
          <Typography.Text
            type={partnersError ? "danger" : "secondary"}
            strong={!partnersError}
            style={labelStyle}
          >
            {partnersError
              ? "Registry partner tidak tersedia"
              : "Kredensial mitra disimpan di Vault dan dirotasi berkala. Semua akses tercatat."}
          </Typography.Text>
        </Flex>
      </Card>

      <Modal
        title="Daftarkan mitra baru"
        open={isModalOpen}
        onCancel={() => {
          registerPartner.reset();
          setIsModalOpen(false);
          form.resetFields();
        }}
        onOk={() => form.submit()}
        confirmLoading={registerPartner.isPending}
        okText="Daftar"
        cancelText="Batal"
      >
        {registerPartner.isError && (
          <Alert
            type="error"
            showIcon
            title="Gagal mendaftarkan mitra. Coba lagi."
            style={{ marginBottom: 16 }}
          />
        )}
        <Form form={form} layout="vertical" onFinish={handleRegister}>
          <Form.Item
            name="name"
            label="Nama mitra"
            rules={[{ required: true, message: "Nama mitra wajib diisi" }]}
          >
            <Input placeholder="Masukkan nama mitra" />
          </Form.Item>
          <Form.Item
            name="email"
            label="Email"
            rules={[
              {
                required: true,
                type: "email",
                message: "Email valid wajib diisi",
              },
            ]}
          >
            <Input placeholder="Masukkan alamat email" />
          </Form.Item>
          <Form.Item
            name="type"
            label="Kategori"
            rules={[{ required: true, message: "Kategori wajib dipilih" }]}
          >
            <Select
              options={[
                { value: "MERCHANT", label: "Merchant" },
                { value: "PAYMENT_GATEWAY", label: "Payment Gateway" },
                { value: "BANK", label: "Bank" },
                { value: "FINTECH", label: "Fintech" },
              ]}
            />
          </Form.Item>
          <Form.Item
            name="phone"
            label="Telepon"
            rules={[{ required: true, message: "Telepon wajib diisi" }]}
          >
            <Input placeholder="Masukkan nomor telepon" />
          </Form.Item>
        </Form>
      </Modal>
    </Space>
  );
}

function partnerStatusBadge(status: string) {
  switch (status) {
    case "ACTIVE":
      return <Tag color="green">Aktif</Tag>;
    case "UNDER_REVIEW":
      return <Tag color="gold">Review</Tag>;
    case "SUSPENDED":
      return <Tag color="red">Ditangguhkan</Tag>;
    default:
      return <Tag>{status}</Tag>;
  }
}
