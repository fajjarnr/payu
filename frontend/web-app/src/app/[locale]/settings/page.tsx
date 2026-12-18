"use client";

import React, { useState } from "react";
import { flushSync } from "react-dom";
import { withViewTransition } from "@/lib/motion";
import {
  Alert,
  Avatar,
  Button,
  Card,
  Col,
  Input,
  Row,
  Space,
  Tabs,
  Typography,
  theme,
} from "antd";
import {
  CheckCircle,
  Loader2,
  Trash2,
} from "@/components/icons";
import { useTranslations } from "next-intl";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import { useAuthStore } from "@/stores/authStore";
import { useUIStore } from '@/stores';
import { useUpdateUser, useLogout } from "@/hooks";
import { notify as toast } from "@/lib/notify";
import BeneficiaryManager from "@/components/account/BeneficiaryManager";
import StatementDownloader from "@/components/settings/statement-downloader";
import {
  ON_BRAND,
  ON_LIME,
} from '@/theme/tokens';

const { Title, Text } = Typography;

interface FormData {
  fullName: string;
  email: string;
  phoneNumber: string;
}

const fieldLabelStyle: React.CSSProperties = {
  display: "block",
  marginBottom: 8,
  fontSize: 13,
  fontWeight: 500,
};

export default function SettingsPage() {
  const t = useTranslations("settings");
  const { token } = theme.useToken();
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const { user, accountId } = useAuthStore();
  const updateUser = useUpdateUser();
  const logoutMutation = useLogout();

  const [formData, setFormData] = useState<FormData>({
    fullName: user?.fullName ?? "",
    email: user?.email ?? "",
    phoneNumber: user?.phoneNumber ?? "",
  });
  const [activeTab, setActiveTab] = useState("profile");
  const userIdentity = `${user?.id ?? ""}|${user?.fullName ?? ""}|${user?.email ?? ""}|${user?.phoneNumber ?? ""}`;
  const [formSeed, setFormSeed] = useState(userIdentity);
  if (formSeed !== userIdentity) {
    setFormSeed(userIdentity);
    setFormData({
      fullName: user?.fullName ?? "",
      email: user?.email ?? "",
      phoneNumber: user?.phoneNumber ?? "",
    });
  }

  const handleInputChange = (field: keyof FormData, value: string) => {
    if (updateUser.isSuccess || updateUser.isError) updateUser.reset();
    setFormData((prev) => ({ ...prev, [field]: value }));
  };

  const handleSubmit = () => {
    if (!user?.id) {
      toast.error(t("profileUpdateError"));
      return;
    }
    updateUser.mutate(
      {
        userId: user.id,
        data: {
          fullName: formData.fullName,
          email: formData.email,
          phoneNumber: formData.phoneNumber,
        },
      },
      {
        onSuccess: () => toast.success(t("profileUpdateSuccess")),
        onError: () => toast.error(t("profileUpdateError")),
      },
    );
  };

  const handleClearSession = () => {
    logoutMutation.mutate();
  };

  const handleCancel = () => {
    if (updateUser.isSuccess || updateUser.isError) updateUser.reset();
    setFormData({
      fullName: user?.fullName ?? "",
      email: user?.email ?? "",
      phoneNumber: user?.phoneNumber ?? "",
    });
  };

  const isDirty =
    formData.fullName !== (user?.fullName ?? "") ||
    formData.email !== (user?.email ?? "") ||
    formData.phoneNumber !== (user?.phoneNumber ?? "");
  const displayName = formData.fullName || t("profileNameFallback");
  const initials =
    displayName
      .trim()
      .split(/\s+/)
      .slice(0, 2)
      .map((part) => part.charAt(0).toUpperCase())
      .join("") || "P";
  const maskedNik = user?.nik
    ? `•••• •••• •••• ${user.nik.replace(/\D/g, "").slice(-4)}`
    : "";


  const profileTab = (
    <Space orientation="vertical" size={24} style={{ width: "100%" }}>
      {/* Alerts */}
      {updateUser.isSuccess && (
        <Alert
          className="animate-receipt-unfold"
          type="success"
          showIcon
          icon={
            <span className="animate-seal-lock" style={{ display: "inline-flex" }}>
              <CheckCircle
                style={{
                  width: 16,
                  height: 16,
                  color: "var(--ant-color-success-text)",
                }}
              />
            </span>
          }
          description={
            <Text style={{ color: "var(--ant-color-success-text)" }}>
              {t("profileUpdateSuccess")}
            </Text>
          }
        />
      )}
      {updateUser.isError && (
        <Alert
          type="error"
          description={<Text type="danger">{t("profileUpdateError")}</Text>}
        />
      )}

      {/* Identity row: avatar, name, membership tier and contact email */}
      <Row gutter={[16, 16]} align="middle">
        <Col flex="none">
          <Avatar
            size={52}
            style={{
              backgroundColor: token.colorPrimary,
              color: onPrimary,
              fontSize: 17,
              fontWeight: 600,
            }}
          >
            {initials}
          </Avatar>
        </Col>
        <Col flex="auto" style={{ minWidth: 0 }}>
          <Space orientation="vertical" size={2} style={{ width: "100%" }}>
            <Text
              key={displayName}
              className="animate-amount-settle"
              strong
              style={{ display: "block", fontSize: 16 }}
            >
              {displayName}
            </Text>
            <Text type="secondary" style={{ fontSize: 13 }}>
              {`${t("premiumMember")}${formData.email ? ` · ${formData.email}` : ""}`}
            </Text>
          </Space>
        </Col>
      </Row>

      <Row gutter={[16, 16]}>
        <Col xs={24} md={12}>
          <Space orientation="vertical" size={0} style={{ width: "100%" }}>
            <label htmlFor="settings-fullname" style={fieldLabelStyle}>
              {t("form.fullName")}
            </label>
            <Input
              id="settings-fullname"
              type="text"
              value={formData.fullName}
              onChange={(e) => handleInputChange("fullName", e.target.value)}
              placeholder={t("form.fullNamePlaceholder")}
              disabled={updateUser.isPending}
            />
          </Space>
        </Col>
        <Col xs={24} md={12}>
          <Space orientation="vertical" size={0} style={{ width: "100%" }}>
            <label htmlFor="settings-email" style={fieldLabelStyle}>
              {t("form.contactEmail")}
            </label>
            <Input
              id="settings-email"
              type="email"
              autoComplete="email"
              value={formData.email}
              onChange={(e) => handleInputChange("email", e.target.value)}
              placeholder={t("emailPlaceholder")}
              disabled={updateUser.isPending}
            />
          </Space>
        </Col>
        <Col xs={24} md={12}>
          <Space orientation="vertical" size={0} style={{ width: "100%" }}>
            <label htmlFor="settings-phone" style={fieldLabelStyle}>
              {t("form.phone")}
            </label>
            <Input
              id="settings-phone"
              type="tel"
              autoComplete="tel"
              value={formData.phoneNumber}
              onChange={(e) =>
                handleInputChange("phoneNumber", e.target.value)
              }
              placeholder="+62 812-3456-7890"
              disabled={updateUser.isPending}
            />
          </Space>
        </Col>
        <Col xs={24} md={12}>
          <Space orientation="vertical" size={0} style={{ width: "100%" }}>
            <label htmlFor="settings-nik" style={fieldLabelStyle}>
              {t("nik")}
            </label>
            <Input
              id="settings-nik"
              type="text"
              value={maskedNik}
              disabled
              aria-describedby="settings-nik-hint"
            />
            <Text
              id="settings-nik-hint"
              type="secondary"
              style={{ fontSize: 12, marginTop: 6, display: "block" }}
            >
              {t("ekycVerified")}
            </Text>
          </Space>
        </Col>
      </Row>

      <Row justify="space-between" align="middle" gutter={[12, 12]}>
        <Col>
          <Button type="text" danger onClick={handleClearSession}>
            <Trash2 style={{ width: 18, height: 18, marginRight: 6 }} />
            {t("clearSession")}
          </Button>
        </Col>
        <Col>
          <Space size={12}>
            <Button onClick={handleCancel} disabled={updateUser.isPending || !isDirty}>
              {t("cancel")}
            </Button>
            <Button
              type="primary"
              onClick={handleSubmit}
              disabled={updateUser.isPending || !user?.id || !isDirty}
            >
              {updateUser.isPending ? (
                <>
                  <Loader2
                    className="animate-spin"
                    style={{ width: 16, height: 16, marginRight: 8 }}
                  />
                  {t("saving")}
                </>
              ) : (
                t("syncProfile")
              )}
            </Button>
          </Space>
        </Col>
      </Row>
    </Space>
  );

  const tabs = [
    {
      key: "profile",
      label: t("menu.profile"),
      children: profileTab,
    },
    {
      key: "beneficiaries",
      label: t("menu.beneficiaries"),
      children: <BeneficiaryManager accountId={accountId ?? ""} />,
    },
    {
      key: "statements",
      label: t("menu.eStatement"),
      children: (
        <Space orientation="vertical" size={16} style={{ width: "100%" }}>
          <div>
            <Title level={2} style={{ margin: 0 }}>
              {t("menu.eStatement")}
            </Title>
            <Text type="secondary">{t("eStatementSubtitle")}</Text>
          </div>
          <StatementDownloader />
        </Space>
      ),
    },
  ];

  return (
    <DashboardLayout>
      <PageHeader title={t("header.title")} subtitle={t("header.subtitle")} />
      <Card styles={{ body: { paddingTop: 12 } }}>
        <div style={{ viewTransitionName: "settings-tab-panel" }}>
          <Tabs
            activeKey={activeTab}
            onChange={(key) =>
              withViewTransition(() => flushSync(() => setActiveTab(key)))
            }
            items={tabs}
          />
        </div>
      </Card>
    </DashboardLayout>
  );
}
