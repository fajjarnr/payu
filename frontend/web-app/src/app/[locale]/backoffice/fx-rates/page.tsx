"use client";

import React, { useState } from "react";
import { useTranslations } from "next-intl";
import type { CSSProperties, ReactNode } from "react";
import {
  TrendingUp,
  Search,
  RefreshCw,
  ArrowRightLeft,
  CheckCircle2,
  Lock,
} from "@/components/icons";
import {
  Alert,
  Avatar,
  Card,
  Col,
  Divider,
  Empty,
  Flex,
  Input,
  Row,
  Space,
  Table,
  Tag,
  Typography,
} from "antd";
import type { TableColumnsType } from "antd";
import type { FxRateResponse } from "@/services";
import { useAllFxRates } from "@/hooks/useFx";
import StatCards from "../_components/StatCards";
import PageHeader from "@/components/PageHeader";
import PanelTitle from "../_components/PanelTitle";

function highlightPair(pair: string, query: string): ReactNode {
  const term = query.trim();
  if (!term) return pair;
  const index = pair.toLowerCase().indexOf(term.toLowerCase());
  if (index < 0) return pair;
  return (
    <>
      {pair.slice(0, index)}
      <mark
        style={{
          background: "var(--ant-color-primary-bg)",
          color: "var(--ant-color-primary-text)",
          padding: 0,
        }}
      >
        {pair.slice(index, index + term.length)}
      </mark>
      {pair.slice(index + term.length)}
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

export default function FxRatesAdminPage() {
  const t = useTranslations("backoffice");
  const [searchTerm, setSearchTerm] = useState("");
  const { data: fxRates, isLoading, error } = useAllFxRates();
  const filteredRates = (fxRates ?? []).filter((fx) =>
    `${fx.fromCurrency}/${fx.toCurrency}`
      .toLowerCase()
      .includes(searchTerm.toLowerCase()),
  );
  const marketLive = !error && (fxRates?.length ?? 0) > 0;
  const columns: TableColumnsType<FxRateResponse> = [
    {
      key: "pair",
      title: "Mata uang",
      render: (_, fx) => (
        <Flex align="center" gap={12}>
          <Avatar
            shape="square"
            size={40}
            style={{
              background: "var(--ant-color-primary-bg)",
              color: "var(--ant-color-primary-text)",
            }}
            icon={<ArrowRightLeft style={{ fontSize: 20 }} />}
          />
          <Typography.Text
            strong
            style={{ fontSize: 14, letterSpacing: "0.1em" }}
          >
            {highlightPair(`${fx.fromCurrency}/${fx.toCurrency}`, searchTerm)}
          </Typography.Text>
        </Flex>
      ),
    },
    {
      key: "rate",
      title: "Kurs",
      render: (_, fx) => (
        <Typography.Text
          key={String(fx.rate)}
          code
          strong
          className="animate-amount-settle"
          style={{ fontSize: 14 }}
        >
          {fx.rate}
        </Typography.Text>
      ),
    },
    {
      key: "trend",
      title: "Tren",
      render: () => (
        <Typography.Text type="secondary" strong style={labelStyle}>
          -
        </Typography.Text>
      ),
    },
    {
      key: "spread",
      title: "Spread (%)",
      render: () => (
        <Typography.Text strong style={{ fontSize: 12 }}>
          -
        </Typography.Text>
      ),
    },
    {
      key: "mode",
      title: "Mode sinkron",
      render: () => <Tag color="green">Auto</Tag>,
    },
    {
      key: "updated",
      title: "Terakhir diperbarui",
      render: (_, fx) => (
        <Space orientation="vertical" size={2}>
          <Typography.Text style={{ fontSize: 12 }}>
            {new Date(fx.validFrom).toLocaleTimeString("id-ID")}
          </Typography.Text>
          <Typography.Text type="secondary" strong style={labelStyle}>
            {new Date(fx.validFrom).toLocaleDateString("id-ID")}
          </Typography.Text>
        </Space>
      ),
    },
  ];
  return (
    <Space orientation="vertical" size={24} style={{ width: "100%" }}>
      <PageHeader title="FX Rates" subtitle="Kelola kurs dan spread valuta asing." />
      <StatCards
        stats={[
          {
            label: "Pasangan aktif",
            value: isLoading ? "…" : String(fxRates?.length ?? 0),
            icon: TrendingUp,
          },
          {
            label: "Penyedia sinkron",
            value: isLoading ? "…" : error ? "DOWN" : "LIVE",
            icon: RefreshCw,
          },
          { label: "Override manual", value: "-", icon: Lock },
          {
            label: "Status pasar",
            value: isLoading ? "…" : marketLive ? "LIVE" : "DEGRADED",
            icon: CheckCircle2,
          },
        ]}
      />

      <Card style={{ borderRadius: 24 }}>
        <Flex gap={16} wrap align="center" justify="space-between">
          <Input
            aria-label="Cari pasangan mata uang"
            placeholder="Cari pasangan mata uang..."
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
        title={<PanelTitle title="Kurs mata uang" subtitle="Kurs langsung dan override manual" />}
        style={{ borderRadius: 24 }}
        styles={{ body: { padding: 0, overflow: "hidden" } }}
      >
        <div style={{ viewTransitionName: "fx-board" }}>
        <Table<FxRateResponse>
          scroll={{ x: "max-content" }}
          columns={columns}
          dataSource={filteredRates}
          rowKey="id"
          rowClassName={() => "payu-participant-row"}
          pagination={false}
          loading={isLoading}
          locale={{
            emptyText: error ? "Gagal memuat kurs" : "Tidak ada kurs ditemukan",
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
          <Typography.Text type="secondary" strong style={labelStyle}>
            Status koneksi pasar:{" "}
            {isLoading ? (
              "…"
            ) : marketLive ? (
              <Typography.Text
                strong
                style={{ color: "var(--ant-color-primary-text)" }}
              >
                Terhubung
              </Typography.Text>
            ) : (
              <Typography.Text
                strong
                style={{ color: "var(--ant-color-error)" }}
              >
                Terganggu
              </Typography.Text>
            )}
          </Typography.Text>
        </Flex>
      </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Flex vertical gap={16} style={{ height: "100%" }}>
            <Card
              title={<PanelTitle title={t("fx.rateEditorTitle")} />}
              style={{ borderRadius: 24 }}
            >
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={t("fx.manualAdjustmentEmpty")}
              />
            </Card>
            <Alert
              type="warning"
              showIcon
              title={t("fx.manualPublishNote")}
            />
          </Flex>
        </Col>
      </Row>
    </Space>
  );
}
