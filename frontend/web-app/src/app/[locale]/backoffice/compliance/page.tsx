"use client";

import React, { useState } from "react";
import { flushSync } from "react-dom";
import { useTranslations } from "next-intl";
import { withViewTransition } from "@/lib/motion";
import type { CSSProperties } from "react";
import {
  Shield,
  Search,
  FileText,
  ClipboardCheck,
  AlertTriangle,
  Lock,
  UserCheck,
  Download,
  History,
  Settings,
  CheckCircle2,
} from "@/components/icons";
import {
  Avatar,
  Button,
  Card,
  Col,
  Divider,
  Empty,
  Flex,
  Input,
  Progress,
  Row,
  Space,
  Table,
  Tag,
  Typography,
} from "antd";
import type { TableColumnsType } from "antd";
import { useAuditReports, useFailedAccessAudits } from "@/hooks";
import type { AuditReport } from "@/services";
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

type ComplianceAuditRow = {
  id: string;
  event: string;
  resource: string;
  user: string;
  ip: string;
  risk: string;
  timestamp: string;
};

function toAuditRow(report: AuditReport): ComplianceAuditRow {
  const risk =
    report.overallStatus === "FAIL"
      ? "HIGH"
      : report.overallStatus === "WARNING"
        ? "MEDIUM"
        : "LOW";

  return {
    id: report.id,
    event: `AUDIT_${report.standard}`,
    resource: report.transactionId || report.merchantId,
    user: report.createdBy,
    ip: "N/A",
    risk,
    timestamp: report.createdAt,
  };
}

export default function CompliancePage() {
  const t = useTranslations("backoffice");
  const [auditFilter, setAuditFilter] = useState<{
    transactionId?: string;
    merchantId?: string;
  }>({});
  const [exportedAt, setExportedAt] = useState<string | null>(null);
  const {
    data: auditReportsData,
    isLoading,
    isError: auditError,
  } = useAuditReports(auditFilter);
  const { data: failedAccessData } = useFailedAccessAudits();

  const hasAuditFilter = Object.keys(auditFilter).length > 0;

  // The search box accepts either identifier: a UUID-shaped value is a
  // transaction ID, anything else is a merchant ID. Both map 1:1 onto the
  // controller's search parameters.
  const handleAuditSearch = (value: string) => {
    const term = value.trim();
    if (!term) {
      withViewTransition(() => flushSync(() => setAuditFilter({})));
      return;
    }
    const next = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(
      term,
    )
      ? { transactionId: term }
      : { merchantId: term };
    withViewTransition(() => flushSync(() => setAuditFilter(next)));
  };

  const auditLogs = Array.isArray(auditReportsData)
    ? auditReportsData.map(toAuditRow)
    : [];

  // No invented number while the failed-access stream is still loading.
  const highRiskCount = Array.isArray(failedAccessData)
    ? failedAccessData.length
    : 0;

  const complianceChecks = (Array.isArray(auditReportsData) ? auditReportsData : []).flatMap(
    (report) => report.checks ?? [],
  );
  const checkSummary = Array.from(
    new Map(complianceChecks.map((check) => [check.checkId, check])).values(),
  );
  const passedChecks = complianceChecks.filter((check) => check.status === "PASS").length;
  const findings = checkSummary.filter(
    (check) => check.status === "FAIL" || check.status === "WARNING",
  );
  const controlScore = complianceChecks.length
    ? Math.round((passedChecks / complianceChecks.length) * 100)
    : null;

  const handleExport = () => {
    const data = Array.isArray(auditReportsData) ? auditReportsData : [];
    const blob = new Blob([JSON.stringify(data, null, 2)], {
      type: "application/json",
    });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `audit-report-${new Date().toISOString().split("T")[0]}.json`;
    a.click();
    URL.revokeObjectURL(url);
    withViewTransition(() =>
      flushSync(() =>
        setExportedAt(
          new Date().toLocaleString("id-ID", {
            day: "numeric",
            month: "short",
            hour: "2-digit",
            minute: "2-digit",
          }),
        ),
      ),
    );
    window.setTimeout(() => setExportedAt(null), 3200);
    notify.success("Laporan audit diekspor");
  };

  const columns: TableColumnsType<ComplianceAuditRow> = [
    {
      key: "id",
      title: "ID",
      render: (_, log) => (
        <Typography.Text code strong style={{ fontSize: 12 }}>
          {log.id}
        </Typography.Text>
      ),
    },
    {
      key: "event",
      title: "Aktivitas",
      render: (_, log) => (
        <Flex align="center" gap={12}>
          <Avatar
            shape="square"
            size={32}
            style={{
              background: "var(--ant-color-fill-tertiary)",
              color: "var(--ant-color-text-secondary)",
            }}
            icon={eventIcon(log.event)}
          />
          <Space orientation="vertical" size={0}>
            <Typography.Text strong style={{ fontSize: 12 }}>
              {log.event}
            </Typography.Text>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {log.resource}
            </Typography.Text>
          </Space>
        </Flex>
      ),
    },
    {
      key: "user",
      title: "Aktor",
      render: (_, log) => (
        <Space>
          <Tag color="blue">Admin</Tag>
          <Typography.Text strong style={{ fontSize: 12 }}>
            {log.user}
          </Typography.Text>
        </Space>
      ),
    },
    {
      key: "ip",
      title: "Alamat IP",
      render: (_, log) => (
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          {log.ip}
        </Typography.Text>
      ),
    },
    {
      key: "risk",
      title: "Risiko",
      render: (_, log) => riskBadge(log.risk),
    },
    {
      key: "timestamp",
      title: "Waktu",
      align: "right",
      render: (_, log) => (
        <Space orientation="vertical" size={2} style={{ textAlign: "right" }}>
          <Typography.Text style={{ fontSize: 12 }}>
            {new Date(log.timestamp).toLocaleTimeString("id-ID")}
          </Typography.Text>
          <Typography.Text type="secondary" strong style={labelStyle}>
            {new Date(log.timestamp).toLocaleDateString("id-ID")}
          </Typography.Text>
        </Space>
      ),
    },
  ];

  return (
    <Space orientation="vertical" size={24} style={{ width: "100%" }}>
      <PageHeader title="Compliance Audit" subtitle="Jejak audit, akses, dan kepatuhan regulator." />
      <StatCards
        stats={[
          { label: "Skor keamanan", value: "-", icon: Shield },
          {
            label: "Log audit (24 jam)",
            value: isLoading ? "..." : String(auditLogs.length),
            icon: History,
          },
          {
            label: "Akses gagal",
            value: String(highRiskCount),
            icon: AlertTriangle,
          },
          {
            label: "Status regulasi",
            value: "-",
            icon: ClipboardCheck,
          },
        ]}
      />

      <Card style={{ borderRadius: 24 }}>
        <Flex gap={16} wrap align="center" justify="space-between">
          <Flex gap={16} wrap style={{ flex: 1 }}>
            <Input.Search
              allowClear
              aria-label="Cari audit berdasarkan Transaction ID atau Merchant ID"
              placeholder="Cari Transaction ID atau Merchant ID..."
              prefix={
                <Search
                  style={{
                    fontSize: 16,
                    color: "var(--ant-color-text-secondary)",
                  }}
                />
              }
              onSearch={handleAuditSearch}
              style={{ flex: 1, minWidth: 200, maxWidth: 384 }}
            />
          </Flex>
          <Flex gap={16} wrap>
            <Button
              type="primary"
              icon={<Download style={{ fontSize: 16 }} />}
              onClick={handleExport}
            >
              Ekspor
            </Button>
          </Flex>
        </Flex>
      </Card>

      {exportedAt && (
        <Card style={{ borderRadius: 24, viewTransitionName: "compliance-export" }}>
          <Flex
            role="status"
            aria-live="polite"
            align="center"
            gap={12}
            className="animate-receipt-unfold"
          >
            <span
              className="animate-seal-lock"
              style={{
                width: 40,
                height: 40,
                borderRadius: "50%",
                background: "var(--ant-color-primary-bg)",
                display: "grid",
                placeItems: "center",
                flex: "none",
              }}
            >
              <CheckCircle2
                style={{
                  width: 20,
                  height: 20,
                  color: "var(--ant-color-primary-text)",
                }}
              />
            </span>
            <div>
              <Typography.Text strong style={{ display: "block" }}>
                Laporan audit diekspor
              </Typography.Text>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {exportedAt}
              </Typography.Text>
            </div>
          </Flex>
        </Card>
      )}

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={16}>
      <Card
        title={<PanelTitle title="Jejak audit" subtitle="Semua aksi operator tercatat" />}
        style={{ borderRadius: 24 }}
        styles={{ body: { padding: 0, overflow: "hidden" } }}
      >
        <div style={{ viewTransitionName: "compliance-audit" }}>
        <Table<ComplianceAuditRow>
          scroll={{ x: "max-content" }}
          columns={columns}
          dataSource={auditLogs}
          rowKey="id"
          rowClassName={() => "payu-participant-row"}
          pagination={false}
          loading={isLoading}
          locale={{
            emptyText: auditError ? (
              "Audit stream tidak tersedia, periksa koneksi gateway"
            ) : !hasAuditFilter ? (
              <Space orientation="vertical" size={4} align="center">
                <Typography.Text strong>
                  Belum ada pencarian audit
                </Typography.Text>
                <Typography.Text type="secondary">
                  Masukkan Transaction ID atau Merchant ID untuk mencari laporan
                  audit
                </Typography.Text>
              </Space>
            ) : (
              "Tidak ada laporan audit untuk pencarian ini"
            ),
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
            type={auditError ? "danger" : "secondary"}
            strong={!auditError}
            style={labelStyle}
          >
            {auditError
              ? "Aliran audit tidak tersedia"
              : hasAuditFilter
              ? "Aliran audit aktif"
              : "Aliran audit siaga, masukkan pencarian"}
          </Typography.Text>
        </Flex>
      </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Flex vertical gap={16} style={{ height: "100%" }}>
            <Card
              title={<PanelTitle title={t("compliance.controlsTitle")} />}
              extra={<Tag>{controlScore === null ? t("legal.none") : `${controlScore}%`}</Tag>}
              style={{ borderRadius: 24 }}
            >
              {checkSummary.length === 0 ? (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description={t("compliance.controlsEmpty")}
                />
              ) : (
                <Flex vertical gap={12}>
                  {checkSummary.slice(0, 5).map((check) => (
                    <Flex key={check.checkId} vertical gap={4}>
                      <Flex align="center" justify="space-between" gap={8}>
                        <Typography.Text style={{ fontSize: 13 }}>
                          {check.description}
                        </Typography.Text>
                        <Tag color={check.status === "PASS" ? "green" : "gold"}>
                          {check.status}
                        </Tag>
                      </Flex>
                      <Progress
                        className="payu-goal-progress"
                        percent={check.status === "PASS" ? 100 : 0}
                        showInfo={false}
                        size="small"
                      />
                    </Flex>
                  ))}
                </Flex>
              )}
            </Card>
            <Card
              title={<PanelTitle title={t("compliance.findingsTitle")} />}
              style={{ borderRadius: 24 }}
            >
              {findings.length === 0 ? (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description={t("compliance.findingsEmpty")}
                />
              ) : (
                <Flex vertical gap={8}>
                  {findings.map((check) => (
                    <Typography.Text key={check.checkId} style={{ fontSize: 13 }}>
                      • {check.description}
                    </Typography.Text>
                  ))}
                </Flex>
              )}
            </Card>
          </Flex>
        </Col>
      </Row>
    </Space>
  );
}

function riskBadge(risk: string) {
  switch (risk) {
    case "LOW":
      return <Tag color="green">Risiko rendah</Tag>;
    case "MEDIUM":
      return <Tag color="gold">Risiko sedang</Tag>;
    case "HIGH":
      return <Tag color="red">Risiko tinggi</Tag>;
    default:
      return <Tag>{risk}</Tag>;
  }
}

function eventIcon(event: string) {
  if (event.includes("ACCESS"))
    return <Lock style={{ fontSize: 16, color: "var(--ant-color-primary-text)" }} />;
  if (event.includes("PII"))
    return (
      <UserCheck style={{ fontSize: 16, color: "var(--ant-color-error)" }} />
    );
  if (event.includes("CHANGE"))
    return (
      <Settings style={{ fontSize: 16, color: "var(--ant-color-warning)" }} />
    );
  return (
    <FileText style={{ fontSize: 16, color: "var(--ant-color-primary-text)" }} />
  );
}
