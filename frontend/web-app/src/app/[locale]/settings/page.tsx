"use client";

import React, { useState } from "react";
import {
  Alert,
  Avatar,
  Button,
  Card,
  Col,
  Divider,
  Input,
  Row,
  Space,
  Tabs,
  Tag,
  Typography,
  theme,
} from "antd";
import {
  CheckCircle,
  Loader2,
  Trash2,
  User,
} from "@/components/icons";
import { useTranslations } from "next-intl";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import { useAuthStore } from "@/stores/authStore";
import { useUpdateUser, useLogout } from "@/hooks";
import { notify as toast } from "@/lib/notify";
import BeneficiaryManager from "@/components/account/BeneficiaryManager";
import StatementDownloader from "@/components/settings/statement-downloader";
import { SkipLink } from "@/lib/a11y";
import {
  ON_BRAND,
} from '@/theme/tokens';

const { Title, Text } = Typography;

interface FormData {
  fullName: string;
  email: string;
  phoneNumber: string;
}

const fieldLabelStyle: React.CSSProperties = {
  display: "block",
  marginBottom: 6,
  fontSize: 12,
  fontWeight: 600,
  textTransform: "uppercase",
  letterSpacing: "0.08em",
};

export default function SettingsPage() {
  const t = useTranslations("settings");
  const { token } = theme.useToken();
  const { user, accountId } = useAuthStore();
  const updateUser = useUpdateUser();
  const logoutMutation = useLogout();

  const [formData, setFormData] = useState<FormData>({
    fullName: user?.fullName ?? "",
    email: user?.email ?? "",
    phoneNumber: user?.phoneNumber ?? "",
  });

  const handleInputChange = (field: keyof FormData, value: string) => {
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
    setFormData({
      fullName: user?.fullName ?? "",
      email: user?.email ?? "",
      phoneNumber: user?.phoneNumber ?? "",
    });
  };


  const profileTab = (
    <Space orientation="vertical" size={24} style={{ width: "100%" }}>
      {/* Alerts */}
      {updateUser.isSuccess && (
        <Alert
          type="success"
          showIcon
          icon={
            <CheckCircle
              style={{
                width: 16,
                height: 16,
                color: "var(--ant-color-success-text)",
              }}
            />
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

      {/* Identity row: avatar, name, membership, account meta */}
      <Row gutter={[16, 16]} align="middle">
        <Col flex="none">
          <Avatar
            size={56}
            shape="square"
            style={{
              backgroundColor: token.colorPrimary,
              color: ON_BRAND,
              fontSize: 22,
              fontWeight: 600,
              borderRadius: 16,
            }}
          >
            {formData.fullName
              ? formData.fullName.charAt(0).toUpperCase()
              : "P"}
          </Avatar>
        </Col>
        <Col flex="auto" style={{ minWidth: 0 }}>
          <Space orientation="vertical" size={2} style={{ width: "100%" }}>
            <Text strong style={{ fontSize: 18 }}>
              {formData.fullName || t("profileNameFallback")}
            </Text>
            <Space size={8} wrap>
              <Tag color="success" style={{ marginInlineEnd: 0 }}>
                {t("premiumMember")}
              </Tag>
              {formData.email ? (
                <Text type="secondary" style={{ fontSize: 13 }}>
                  {formData.email}
                </Text>
              ) : null}
            </Space>
          </Space>
        </Col>
      </Row>

      <Row gutter={[16, 8]}>
        <Col xs={24} sm={12}>
          <div
            style={{
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              gap: 12,
              padding: "10px 0",
              borderBottom: `1px solid ${token.colorBorderSecondary}`,
            }}
          >
            <Text type="secondary" style={{ fontSize: 13 }}>
              {t("accountId")}
            </Text>
            <Text strong style={{ fontFamily: "monospace", fontSize: 13 }}>
              {user?.id?.slice(0, 12) || t("accountIdUnavailable")}
            </Text>
          </div>
        </Col>
        <Col xs={24} sm={12}>
          <div
            style={{
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              gap: 12,
              padding: "10px 0",
              borderBottom: `1px solid ${token.colorBorderSecondary}`,
            }}
          >
            <Text type="secondary" style={{ fontSize: 13 }}>
              {t("status")}
            </Text>
            <Text strong style={{ color: token.colorSuccessText, fontSize: 13 }}>
              {t("ekycVerified")}
            </Text>
          </div>
        </Col>
      </Row>

      <Divider style={{ margin: 0 }} />

      {/* Profile credentials */}
      <Row gutter={[16, 16]} align="middle">
        <Col flex="none">
          <div
            aria-hidden="true"
            style={{
              width: 48,
              height: 48,
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              borderRadius: token.borderRadiusLG,
              backgroundColor: token.colorPrimaryBg,
              border: `1px solid ${token.colorPrimaryBorder}`,
              color: token.colorPrimaryText,
            }}
          >
            <User style={{ width: 22, height: 22 }} />
          </div>
        </Col>
        <Col flex="auto">
          <Title level={2} style={{ margin: 0, fontSize: 20 }}>
            {t("profileCredentials")}
          </Title>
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
              type="text"
              value={formData.phoneNumber}
              onChange={(e) =>
                handleInputChange("phoneNumber", e.target.value)
              }
              placeholder="+62 812-3456-7890"
              disabled={updateUser.isPending}
            />
          </Space>
        </Col>
      </Row>

      <Row justify="end" gutter={[12, 12]}>
        <Col>
          <Button danger onClick={handleClearSession}>
            <Trash2 style={{ width: 18, height: 18, marginRight: 6 }} />
            {t("clearSession")}
          </Button>
        </Col>
        <Col>
          <Button onClick={handleCancel} disabled={updateUser.isPending}>
            {t("cancel")}
          </Button>
        </Col>
        <Col>
          <Button
            type="primary"
            onClick={handleSubmit}
            disabled={updateUser.isPending || !user?.id}
          >
            {updateUser.isPending ? (
              <>
                <Loader2
                  // F-07: the class variant is what globals.css
                  // disables under prefers-reduced-motion; an inline
                  // animation would keep spinning.
                  className="animate-spin"
                  style={{ width: 16, height: 16, marginRight: 8 }}
                />
                {t("saving")}
              </>
            ) : (
              t("syncProfile")
            )}
          </Button>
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
      <SkipLink />
      <PageHeader title={t("header.title")} subtitle={t("header.subtitle")} />
      <Card styles={{ body: { paddingTop: 12 } }}>
        <Tabs items={tabs} />
      </Card>
    </DashboardLayout>
  );
}
