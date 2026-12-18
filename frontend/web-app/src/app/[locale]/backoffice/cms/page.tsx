"use client";

import React, { useState } from "react";
import { flushSync } from "react-dom";
import { useTranslations } from "next-intl";
import { withViewTransition } from "@/lib/motion";
import type { CSSProperties } from "react";
import Image from "next/image";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import {
  Plus,
  Search,
  MoreHorizontal,
  Edit,
  Trash2,
  Eye,
  CheckCircle2,
  Clock,
  AlertCircle,
  Image as ImageIcon,
  ExternalLink,
  FileText,
  Gift,
} from "@/components/icons";
import {
  Button,
  Card,
  Col,
  Divider,
  Dropdown,
  Empty,
  Flex,
  Input,
  Modal,
  Progress,
  Row,
  Select,
  Space,
  Table,
  Tag,
  Typography,
  InputNumber,
} from "antd";
import type { MenuProps, TableColumnsType } from "antd";
import type { Content } from "@/services";
import { useActiveContent } from "@/hooks/useCMS";
import { notify as toast } from "@/lib/notify";
import PageHeader from "@/components/PageHeader";
import { MutationPresets } from "@/lib/mutation-config";
import CMSService from "@/services/CMSService";
import StatCards from "../_components/StatCards";
import PanelTitle from "../_components/PanelTitle";

const labelStyle: CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  color: "var(--ant-color-text-secondary)",
  textTransform: "uppercase",
  letterSpacing: "0.1em",
};

type ContentTypeOption = "BANNER" | "PROMO" | "ALERT" | "POPUP";
type ActionTypeOption = "LINK" | "DEEP_LINK" | "DISMISS";
type ContentStatus = "ACTIVE" | "PAUSED" | "ARCHIVED";

interface ContentFormState {
  title: string;
  contentType: ContentTypeOption;
  description: string;
  imageUrl: string;
  actionUrl: string;
  actionType: ActionTypeOption;
  startDate: string;
  endDate: string;
  priority: number;
}

const emptyForm: ContentFormState = {
  title: "",
  contentType: "BANNER",
  description: "",
  imageUrl: "",
  actionUrl: "",
  actionType: "LINK",
  startDate: "",
  endDate: "",
  priority: 5,
};

function formToPayload(form: ContentFormState) {
  return {
    title: form.title,
    contentType: form.contentType,
    description: form.description,
    imageUrl: form.imageUrl || undefined,
    actionUrl: form.actionUrl || undefined,
    actionType: form.actionType,
    startDate: form.startDate
      ? new Date(form.startDate).toISOString()
      : undefined,
    endDate: form.endDate ? new Date(form.endDate).toISOString() : undefined,
    priority: form.priority,
  };
}

function contentToForm(content: Content): ContentFormState {
  return {
    title: content.title,
    contentType: (content.contentType as ContentTypeOption) || "BANNER",
    description: content.description,
    imageUrl: content.imageUrl,
    actionUrl: content.actionUrl,
    actionType: (content.actionType as ActionTypeOption) || "LINK",
    startDate: content.startDate
      ? new Date(content.startDate).toISOString().split("T")[0]
      : "",
    endDate: content.endDate
      ? new Date(content.endDate).toISOString().split("T")[0]
      : "",
    priority: content.priority,
  };
}

interface ContentFormModalProps {
  open: boolean;
  isEditing: boolean;
  loading: boolean;
  form: ContentFormState;
  onFormChange: (form: ContentFormState) => void;
  onSubmit: () => void;
  onCancel: () => void;
}

function ContentFormModal({
  open,
  isEditing,
  loading,
  form,
  onFormChange,
  onSubmit,
  onCancel,
}: ContentFormModalProps) {
  const update = <K extends keyof ContentFormState>(
    key: K,
    value: ContentFormState[K],
  ) => onFormChange({ ...form, [key]: value });

  return (
    <Modal
      open={open}
      title={isEditing ? "Edit konten" : "Konten baru"}
      onCancel={onCancel}
      onOk={onSubmit}
      okText={isEditing ? "Simpan" : "Buat"}
      confirmLoading={loading}
      width={560}
    >
      <Space orientation="vertical" size={16} style={{ width: "100%" }}>
        <div>
          <Typography.Text
            strong
            style={{ fontSize: 12, display: "block", marginBottom: 4 }}
          >
            Judul
          </Typography.Text>
          <Input
            value={form.title}
            onChange={(e) => update("title", e.target.value)}
            placeholder="Judul konten"
          />
        </div>
        <div>
          <Typography.Text
            strong
            style={{ fontSize: 12, display: "block", marginBottom: 4 }}
          >
            Jenis
          </Typography.Text>
          <Select
            value={form.contentType}
            onChange={(v) => update("contentType", v)}
            style={{ width: "100%" }}
            options={["BANNER", "PROMO", "ALERT", "POPUP"].map((t) => ({
              value: t,
              label: t,
            }))}
          />
        </div>
        <div>
          <Typography.Text
            strong
            style={{ fontSize: 12, display: "block", marginBottom: 4 }}
          >
            Deskripsi
          </Typography.Text>
          <Input.TextArea
            value={form.description}
            onChange={(e) => update("description", e.target.value)}
            rows={3}
            placeholder="Deskripsi konten"
          />
        </div>
        <div>
          <Typography.Text
            strong
            style={{ fontSize: 12, display: "block", marginBottom: 4 }}
          >
            URL gambar
          </Typography.Text>
          <Input
            value={form.imageUrl}
            onChange={(e) => update("imageUrl", e.target.value)}
            placeholder="https://..."
          />
        </div>
        <div>
          <Typography.Text
            strong
            style={{ fontSize: 12, display: "block", marginBottom: 4 }}
          >
            URL aksi
          </Typography.Text>
          <Input
            value={form.actionUrl}
            onChange={(e) => update("actionUrl", e.target.value)}
            placeholder="https://..."
          />
        </div>
        <div>
          <Typography.Text
            strong
            style={{ fontSize: 12, display: "block", marginBottom: 4 }}
          >
            Jenis aksi
          </Typography.Text>
          <Select
            value={form.actionType}
            onChange={(v) => update("actionType", v)}
            style={{ width: "100%" }}
            options={["LINK", "DEEP_LINK", "DISMISS"].map((t) => ({
              value: t,
              label: t,
            }))}
          />
        </div>
        <Flex gap={16}>
          <div style={{ flex: 1 }}>
            <Typography.Text
              strong
              style={{ fontSize: 12, display: "block", marginBottom: 4 }}
            >
              Tanggal mulai
            </Typography.Text>
            <Input
              type="date"
              value={form.startDate}
              onChange={(e) => update("startDate", e.target.value)}
              style={{ width: "100%" }}
            />
          </div>
          <div style={{ flex: 1 }}>
            <Typography.Text
              strong
              style={{ fontSize: 12, display: "block", marginBottom: 4 }}
            >
              Tanggal selesai
            </Typography.Text>
            <Input
              type="date"
              value={form.endDate}
              onChange={(e) => update("endDate", e.target.value)}
              style={{ width: "100%" }}
            />
          </div>
        </Flex>
        <div>
          <Typography.Text
            strong
            style={{ fontSize: 12, display: "block", marginBottom: 4 }}
          >
            Prioritas (1-10)
          </Typography.Text>
          <InputNumber
            value={form.priority}
            onChange={(v) => update("priority", v ?? 1)}
            min={1}
            max={10}
            style={{ width: "100%" }}
          />
        </div>
      </Space>
    </Modal>
  );
}

export default function CMSPage() {
  const t = useTranslations("backoffice");
  const [searchTerm, setSearchTerm] = useState("");
  const [activeTab, setActiveTab] = useState<string>("ALL");
  const [optimisticStatus, setOptimisticStatus] = useState<
    Record<string, Content["status"]>
  >({});
  const [statusFlashId, setStatusFlashId] = useState<string | null>(null);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [editingContent, setEditingContent] = useState<Content | null>(null);
  const [form, setForm] = useState<ContentFormState>(emptyForm);

  const queryClient = useQueryClient();

  const {
    data: banners,
    isLoading: bannersLoading,
    error: bannersError,
  } = useActiveContent("BANNER");
  const { data: promos, isLoading: promosLoading } = useActiveContent("PROMO");
  const { data: alerts, isLoading: alertsLoading } = useActiveContent("ALERT");
  const { data: popups, isLoading: popupsLoading } = useActiveContent("POPUP");
  const isLoading =
    bannersLoading || promosLoading || alertsLoading || popupsLoading;
  const error = bannersError;
  const allContent = [
    ...(banners ?? []),
    ...(promos ?? []),
    ...(alerts ?? []),
    ...(popups ?? []),
  ].map((item) => ({
    ...item,
    status: optimisticStatus[item.id] ?? item.status,
  }));
  const filteredContent = allContent.filter((content) => {
    const matchesSearch =
      content.title.toLowerCase().includes(searchTerm.toLowerCase()) ||
      content.description.toLowerCase().includes(searchTerm.toLowerCase());
    const matchesTab = activeTab === "ALL" || content.contentType === activeTab;
    return matchesSearch && matchesTab;
  });

  const createMutation = useMutation({
    mutationFn: () => CMSService.createContent(formToPayload(form)),
    onSuccess: () => {
      toast.success("Konten berhasil dibuat");
      queryClient.invalidateQueries({ queryKey: ["cms-content"] });
      setIsModalOpen(false);
    },
    onError: () => toast.error("Gagal membuat konten"),
    ...MutationPresets.nonFinancial,
  });

  const updateMutation = useMutation({
    mutationFn: () => {
      if (!editingContent)
        return Promise.reject(new Error("No content to update"));
      return CMSService.updateContent(editingContent.id, formToPayload(form));
    },
    onSuccess: () => {
      toast.success("Konten berhasil diperbarui");
      queryClient.invalidateQueries({ queryKey: ["cms-content"] });
      setIsModalOpen(false);
    },
    onError: () => toast.error("Gagal memperbarui konten"),
    ...MutationPresets.nonFinancial,
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => CMSService.deleteContent(id),
    onSuccess: () => {
      toast.success("Konten berhasil dihapus");
    },
    onError: () => toast.error("Gagal menghapus konten"),
  });

  const statusMutation = useMutation({
    mutationFn: ({ id, status }: { id: string; status: ContentStatus }) =>
      CMSService.updateContentStatus(id, status),
    onSuccess: () => {
      toast.success("Status konten diperbarui");
      queryClient.invalidateQueries({ queryKey: ["cms-content"] });
    },
    onError: () => toast.error("Gagal memperbarui status konten"),
    ...MutationPresets.nonFinancial,
  });

  const openCreateModal = () => {
    setEditingContent(null);
    setForm(emptyForm);
    setIsModalOpen(true);
  };

  const openEditModal = (content: Content) => {
    setEditingContent(content);
    setForm(contentToForm(content));
    setIsModalOpen(true);
  };

  const handleDelete = (content: Content) => {
    Modal.confirm({
      title: "Hapus konten",
      content: `Yakin ingin menghapus "${content.title}"?`,
      okText: "Hapus",
      okButtonProps: { danger: true },
      cancelText: "Batal",
      onOk: () => deleteMutation.mutate(content.id),
    });
  };

  const handleStatusChange = (content: Content, status: ContentStatus) => {
    withViewTransition(() =>
      flushSync(() => {
        setOptimisticStatus((prev) => ({ ...prev, [content.id]: status }));
        setStatusFlashId(content.id);
      }),
    );
    window.setTimeout(
      () =>
        setStatusFlashId((current) =>
          current === content.id ? null : current,
        ),
      1400,
    );
    statusMutation.mutate(
      { id: content.id, status },
      {
        onError: () => {
          setOptimisticStatus((prev) => {
            const next = { ...prev };
            delete next[content.id];
            return next;
          });
        },
      },
    );
  };

  const handleViewDetail = (content: Content) => {
    const url = content.imageUrl || content.actionUrl;
    if (url) window.open(url, "_blank", "noopener,noreferrer");
  };

  const handleSubmit = () => {
    if (editingContent) {
      updateMutation.mutate();
    } else {
      createMutation.mutate();
    }
  };

  const columns: TableColumnsType<Content> = [
    {
      key: "content",
      title: "Konten",
      render: (_, item) => (
        <Flex align="flex-start" gap={16}>
          <div
            style={{
              width: 64,
              height: 64,
              borderRadius: 12,
              background: "var(--ant-color-fill-tertiary)",
              overflow: "hidden",
              position: "relative",
              flexShrink: 0,
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
            }}
          >
            {item.imageUrl ? (
              <Image
                src={item.imageUrl}
                alt={item.title}
                fill
                sizes="64px"
                style={{ objectFit: "cover" }}
                loading="lazy"
              />
            ) : (
              contentTypeIcon(item.contentType)
            )}
          </div>
          <Space orientation="vertical" size={4}>
            <Typography.Text strong style={{ fontSize: 14 }}>
              {item.title}
            </Typography.Text>
            <Typography.Paragraph
              type="secondary"
              style={{ fontSize: 12, maxWidth: 200, margin: 0 }}
              ellipsis={{ rows: 2 }}
            >
              {item.description}
            </Typography.Paragraph>
          </Space>
        </Flex>
      ),
    },
    {
      key: "type",
      title: "Jenis",
      render: (_, item) => (
        <Space>
          {contentTypeIcon(item.contentType)}
          <Typography.Text strong style={labelStyle}>
            {item.contentType}
          </Typography.Text>
        </Space>
      ),
    },
    {
      key: "status",
      title: "Status",
      render: (_, item) => statusBadge(item.status),
    },
    {
      key: "schedule",
      title: "Jadwal",
      render: (_, item) => (
        <Space orientation="vertical" size={4}>
          <Typography.Text style={{ fontSize: 12 }}>
            S: {new Date(item.startDate).toLocaleDateString("id-ID")}
          </Typography.Text>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            E: {new Date(item.endDate).toLocaleDateString("id-ID")}
          </Typography.Text>
        </Space>
      ),
    },
    {
      key: "priority",
      title: "Prioritas",
      render: (_, item) => (
        <Flex align="center" gap={8}>
          <Progress
            className="payu-goal-progress"
            percent={item.priority * 10}
            showInfo={false}
            size="small"
            style={{ width: 48 }}
          />
          <Typography.Text strong style={{ fontSize: 12 }}>
            {item.priority}
          </Typography.Text>
        </Flex>
      ),
    },
    {
      key: "actions",
      title: "Aksi",
      align: "right",
      render: (_, item) => {
        const menuItems: MenuProps["items"] = [
          {
            key: "activate",
            label: (
              <Space>
                <CheckCircle2
                  style={{ fontSize: 16, color: "var(--ant-color-primary-text)" }}
                />
                <Typography.Text strong style={labelStyle}>
                  Aktifkan
                </Typography.Text>
              </Space>
            ),
            onClick: () => handleStatusChange(item, "ACTIVE"),
          },
          {
            key: "pause",
            label: (
              <Space>
                <Clock
                  style={{ fontSize: 16, color: "var(--ant-color-warning)" }}
                />
                <Typography.Text strong style={labelStyle}>
                  Jeda
                </Typography.Text>
              </Space>
            ),
            onClick: () => handleStatusChange(item, "PAUSED"),
          },
          {
            key: "archive",
            label: (
              <Space>
                <Trash2
                  style={{ fontSize: 16, color: "var(--ant-color-error)" }}
                />
                <Typography.Text
                  strong
                  style={{ ...labelStyle, color: "var(--ant-color-error)" }}
                >
                  Arsipkan
                </Typography.Text>
              </Space>
            ),
            onClick: () => handleStatusChange(item, "ARCHIVED"),
          },
        ];

        return (
          <Flex align="center" justify="flex-end" gap={8}>
            {(item.imageUrl || item.actionUrl) && (
              <Button
                type="text"
                icon={<Eye style={{ fontSize: 16 }} />}
                aria-label={`Lihat detail ${item.title}`}
                onClick={() => handleViewDetail(item)}
              />
            )}
            <Button
              type="text"
              icon={<Edit style={{ fontSize: 16 }} />}
              aria-label={`Edit konten ${item.title}`}
              onClick={() => openEditModal(item)}
            />
            <Button
              type="text"
              icon={<Trash2 style={{ fontSize: 16 }} />}
              aria-label={`Hapus konten ${item.title}`}
              onClick={() => handleDelete(item)}
            />
            <Dropdown
              trigger={["click"]}
              placement="bottomRight"
              menu={{ items: menuItems }}
            >
              <Button
                type="text"
                icon={<MoreHorizontal style={{ fontSize: 16 }} />}
                aria-label={`Aksi lainnya untuk ${item.title}`}
              />
            </Dropdown>
          </Flex>
        );
      },
    },
  ];

  return (
    <Space orientation="vertical" size={24} style={{ width: "100%" }}>
      <PageHeader title="CMS Content" subtitle="Kelola konten produk, bantuan, dan kampanye." />
      <StatCards
        stats={[
          {
            label: "Total konten",
            value: String(allContent.length),
            icon: FileText,
          },
          {
            label: "Aktif sekarang",
            value: String(
              allContent.filter((c) => c.status === "ACTIVE").length,
            ),
            icon: CheckCircle2,
          },
          {
            label: "Terjadwal",
            value: String(
              allContent.filter((c) => c.status === "SCHEDULED").length,
            ),
            icon: Clock,
          },
          {
            label: "Menunggu review",
            value: String(
              allContent.filter((c) => c.status === "DRAFT").length,
            ),
            icon: AlertCircle,
          },
        ]}
      />

      <Card style={{ borderRadius: 24 }}>
        <Flex gap={16} wrap align="center" justify="space-between">
          <Select
            aria-label="Pilih tab konten"
            value={activeTab}
            onChange={(value: string) =>
              withViewTransition(() => flushSync(() => setActiveTab(value)))
            }
            style={{ minWidth: 160 }}
            options={["ALL", "BANNER", "PROMO", "ALERT", "POPUP"].map(
              (tab) => ({ value: tab, label: tab }),
            )}
          />
          <Flex gap={16} wrap style={{ flex: 1 }} justify="flex-end">
            <Input
              aria-label="Cari konten"
              placeholder="Cari konten..."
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
              style={{ flex: 1, minWidth: 200, maxWidth: 320 }}
            />
            <Button
              type="primary"
              icon={<Plus style={{ fontSize: 16 }} />}
              onClick={openCreateModal}
            >
              Konten baru
            </Button>
          </Flex>
        </Flex>
      </Card>

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={16}>
        <Card
        title={<PanelTitle title="Semua konten" subtitle="Banner, artikel bantuan, dan halaman legal" />}
        style={{ borderRadius: 24 }}
        styles={{ body: { padding: 0, overflow: "hidden" } }}
      >
        <div style={{ viewTransitionName: "cms-list" }}>
        <Table<Content>
          scroll={{ x: "max-content" }}
          columns={columns}
          dataSource={filteredContent}
          rowKey="id"
          rowClassName={(record) =>
            statusFlashId === record.id ? "payu-row-settle" : ""
          }
          pagination={false}
          loading={isLoading}
          locale={{
            emptyText: error ? "Gagal memuat konten" : "Tidak ada konten ditemukan",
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
            Menampilkan{" "}
            <Typography.Text strong>{filteredContent.length}</Typography.Text>{" "}
            konten
          </Typography.Text>
        </Flex>
      </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card
            title={<PanelTitle title={t("cms.quickEditorTitle")} />}
            extra={<Tag>Draf</Tag>}
            style={{ borderRadius: 24, height: "100%" }}
          >
            <Flex vertical gap={16} align="flex-start">
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={t("cms.quickEditorSub")}
              />
              <Button
                type="primary"
                icon={<Plus style={{ fontSize: 16 }} />}
                onClick={openCreateModal}
              >
                Konten baru
              </Button>
            </Flex>
          </Card>
        </Col>
      </Row>

      <ContentFormModal
        open={isModalOpen}
        isEditing={!!editingContent}
        loading={createMutation.isPending || updateMutation.isPending}
        form={form}
        onFormChange={setForm}
        onSubmit={handleSubmit}
        onCancel={() => setIsModalOpen(false)}
      />
    </Space>
  );
}

function statusBadge(status: string) {
  switch (status) {
    case "ACTIVE":
      return <Tag color="green">Aktif</Tag>;
    case "SCHEDULED":
      return <Tag color="gold">Terjadwal</Tag>;
    case "DRAFT":
      return <Tag>Draf</Tag>;
    case "ARCHIVED":
      return <Tag color="red">Diarsipkan</Tag>;
    default:
      return <Tag>{status}</Tag>;
  }
}

function contentTypeIcon(type: string) {
  switch (type) {
    case "BANNER":
      return (
        <ImageIcon
          style={{ fontSize: 16, color: "var(--ant-color-primary-text)" }}
        />
      );
    case "PROMO":
      return (
        <Gift style={{ fontSize: 16, color: "var(--ant-color-primary-text)" }} />
      );
    case "ALERT":
      return (
        <AlertCircle
          style={{ fontSize: 16, color: "var(--ant-color-error)" }}
        />
      );
    case "POPUP":
      return <ExternalLink style={{ fontSize: 16 }} />;
    default:
      return (
        <FileText
          style={{ fontSize: 16, color: "var(--ant-color-text-secondary)" }}
        />
      );
  }
}
