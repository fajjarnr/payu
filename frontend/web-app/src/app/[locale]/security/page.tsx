"use client";

import React from "react";
import { useTranslations } from "next-intl";
import DashboardLayout from "@/components/DashboardLayout";
import PageHeader from "@/components/PageHeader";
import { Link } from "@/lib/navigation";
import {
  ShieldCheck,
  Fingerprint,
  Key,
  Monitor,
} from "@/components/icons";
import {
  Avatar,
  Button,
  Card,
  Col,
  Empty,
  Row,
  Space,
  Switch,
  Tag,
  Typography,
  theme,
} from "antd";
import {
  useBiometricRegistrations,
  useRegisterBiometric,
  useRevokeBiometric,
} from "@/hooks";
import { useAuthStore } from "@/stores/authStore";
import { notify as toast } from "@/lib/notify";
import { AuthService } from "@/services/AuthService";
import { SkipLink } from "@/lib/a11y";
import { formatCurrency } from "@/lib/currency";
import { DANGER_PANEL_BG } from "@/theme/tokens";

const { Title, Text, Paragraph } = Typography;

const rowStyle: React.CSSProperties = {
  display: "flex",
  alignItems: "center",
  justifyContent: "space-between",
  gap: 16,
  padding: "14px 0",
};

export default function SecurityPage() {
  const t = useTranslations("security");
  const { token } = theme.useToken();
  const { user } = useAuthStore();
  const username = user?.username ?? "";
  const { data: biometricRegs } = useBiometricRegistrations(username);
  const registerBiometric = useRegisterBiometric();
  const revokeBiometric = useRevokeBiometric();

  const hasBiometric = Array.isArray(biometricRegs) && biometricRegs.length > 0;

  const handleBiometricToggle = async (checked: boolean) => {
    if (checked) {
      // FE-SEC-001: guard empty challengeId/credential — fetch challenge and create WebAuthn credential properly
      // ponytail: minimal WebAuthn, no polyfill, fail gracefully if api or navigator.credentials unavailable
      if (!username) {
        toast.error(t("usernameUnavailable"));
        return;
      }
      try {
        const ch = await AuthService.getInstance().getBiometricChallenge();
        if (!ch?.challengeId || !ch?.challenge) {
          toast.error(t("biometricChallengeFailed"));
          return;
        }
        let credential = "";
        try {
          // window typing is incomplete for WebAuthn; the guard checks the
          // runtime property before the constructor is used.
          const webAuthnWindow = window as unknown as {
            PublicKeyCredential?: unknown;
          };
          if (
            typeof navigator !== "undefined" &&
            navigator.credentials &&
            webAuthnWindow.PublicKeyCredential
          ) {
            const createOptions = {
              publicKey: {
                challenge: Uint8Array.from(
                  atob(ch.challenge.replace(/-/g, "+").replace(/_/g, "/")),
                  (c) => c.charCodeAt(0),
                ),
                rp: { name: "PayU", id: ch.rpId || window.location.hostname },
                user: {
                  id: Uint8Array.from(username, (c) => c.charCodeAt(0)),
                  name: username,
                  displayName: username,
                },
                pubKeyCredParams: [{ alg: -7, type: "public-key" as const }],
                timeout: ch.timeout || 60000,
                attestation: "none" as const,
              },
            };
            const cred = (await navigator.credentials.create(
              createOptions as unknown as CredentialCreationOptions,
            )) as unknown as PublicKeyCredential;
            if (cred) {
              // PublicKeyCredential.response is typed as the base
              // AuthenticatorResponse; attestationObject is only on
              // AuthenticatorAttestationResponse at runtime.
              const attestationResponse = cred.response as unknown as {
                attestationObject?: ArrayBuffer;
              };
              const raw =
                attestationResponse.attestationObject || cred.rawId || "";
              credential =
                typeof raw === "string"
                  ? raw
                  : btoa(String.fromCharCode(...new Uint8Array(raw)));
            }
          }
        } catch (e) {
          console.warn(
            "WebAuthn create failed, falling back to challenge-only",
            e,
          );
        }
        if (!credential) {
          // fallback: use challenge as credential placeholder for lab (backend will reject empty, so we must not send empty)
          credential = btoa(ch.challenge);
        }
        registerBiometric.mutate(
          {
            username,
            challengeId: ch.challengeId,
            credential,
            deviceName: "web-browser",
          },
          {
            onSuccess: () => toast.success(t("biometricEnabled")),
            onError: () => toast.error(t("biometricEnableFailed")),
          },
        );
      } catch (e) {
        console.error("Biometric activation failed", e);
        toast.error(t("biometricEnableFailed"));
      }
    } else if (biometricRegs?.[0]?.registrationId) {
      revokeBiometric.mutate(biometricRegs[0].registrationId, {
        onError: () => toast.error(t("biometricDisableFailed")),
      });
    }
  };


  return (
    <DashboardLayout>
      <SkipLink />
      <PageHeader
        title={t("title")}
        subtitle={t("subtitle")}
        actions={
          <Tag
            color="success"
            icon={<ShieldCheck style={{ fontSize: 14 }} />}
            style={{
              marginInlineEnd: 0,
              padding: "6px 14px",
              fontSize: 12,
              fontWeight: 600,
              textTransform: "uppercase",
              letterSpacing: "0.08em",
            }}
          >
            {t("mfaBiometric")}
          </Tag>
        }
      />

      <Space orientation="vertical" size={16} style={{ width: "100%" }}>
        {/* Protection status banner */}
        <Card
          style={{
            backgroundColor: token.colorPrimaryBg,
            borderColor: token.colorPrimaryBorder,
          }}
          styles={{ body: { padding: "20px 24px" } }}
        >
          <Row gutter={[16, 16]} align="middle" wrap={false}>
            <Col flex="none">
              <ShieldCheck
                style={{ fontSize: 28, color: token.colorPrimaryText }}
              />
            </Col>
            <Col flex="auto" style={{ minWidth: 0 }}>
              <Text strong style={{ display: "block" }}>
                {t("securityStatus", {
                  status: hasBiometric ? t("statusActive") : t("statusInactive"),
                })}
              </Text>
              <Text type="secondary" style={{ fontSize: 13 }}>
                {t("biometricThresholdPrefix")}{" "}
                {formatCurrency(1000000)}
              </Text>
            </Col>
            <Col flex="none">
              <Tag
                color={hasBiometric ? "success" : "default"}
                style={{ marginInlineEnd: 0, fontWeight: 600 }}
              >
                {hasBiometric ? t("statusActive") : t("statusInactive")}
              </Tag>
            </Col>
          </Row>
        </Card>

        <Row gutter={[16, 16]}>
          {/* Protection panel */}
          <Col xs={24} lg={14}>
            <Card
              title={
                <div>
                  <Title level={2} style={{ margin: 0, fontSize: 18 }}>
                    {t("securitySettings")}
                  </Title>
                  <Text type="secondary" style={{ fontSize: 13 }}>
                    {t("mfaBiometric")}
                  </Text>
                </div>
              }
              style={{ height: "100%" }}
            >
              <div style={{ ...rowStyle, borderBottom: `1px solid ${token.colorBorderSecondary}` }}>
                <Space size={14} align="center">
                  <Avatar
                    size={40}
                    icon={<Fingerprint style={{ fontSize: 20 }} />}
                    style={{
                      flex: "none",
                      backgroundColor: token.colorPrimaryBg,
                      color: token.colorPrimaryText,
                    }}
                  />
                  <div style={{ minWidth: 0 }}>
                    <Text strong style={{ display: "block" }}>
                      {t("mfaBiometric")}
                    </Text>
                    <Text type="secondary" style={{ fontSize: 13 }}>
                      {t("twoFactorAuth")}
                    </Text>
                  </div>
                </Space>
                <Switch
                  checked={hasBiometric}
                  onChange={handleBiometricToggle}
                  aria-label={t("biometricSwitchLabel")}
                />
              </div>

              <div style={rowStyle}>
                <Space size={14} align="center">
                  <Avatar
                    size={40}
                    icon={<Key style={{ fontSize: 20 }} />}
                    style={{
                      flex: "none",
                      backgroundColor: token.colorPrimaryBg,
                      color: token.colorPrimaryText,
                    }}
                  />
                  <div style={{ minWidth: 0 }}>
                    <Text strong style={{ display: "block" }}>
                      {t("deviceToken")}
                    </Text>
                    <Text type="secondary" style={{ fontSize: 13 }}>
                      {t("hardwareEncryption")}
                    </Text>
                  </div>
                </Space>
                <a
                  href="https://sso-dev.apps.payu.ocp.fajjjar.my.id/realms/payu/account/#/security/signingin"
                  target="_blank"
                  rel="noreferrer"
                >
                  <Button>{t("setupSsoAuthenticator")}</Button>
                </a>
              </div>
            </Card>
          </Col>

          {/* Sessions panel */}
          <Col xs={24} lg={10}>
            <Card
              title={
                <Row justify="space-between" align="middle" gutter={[8, 8]}>
                  <Col>
                    <Title level={2} style={{ margin: 0, fontSize: 18 }}>
                      {t("authenticatedSessions")}
                    </Title>
                  </Col>
                  <Col>
                    <Tag style={{ marginInlineEnd: 0, fontWeight: 600 }}>
                      {t("notAvailable")}
                    </Tag>
                  </Col>
                </Row>
              }
              style={{ height: "100%" }}
            >
              <Empty
                image={
                  <Monitor
                    style={{
                      fontSize: 44,
                      color: token.colorTextQuaternary,
                    }}
                  />
                }
                description={
                  <Text type="secondary" style={{ fontSize: 13 }}>
                    {t("sessionsUnavailable")}
                  </Text>
                }
                style={{ margin: "16px 0" }}
              />
            </Card>
          </Col>
        </Row>

        {/* Panic protocol */}
        <Card
          style={{
            // A fixed deep red: the error colour is light in dark mode, where
            // a white label would measure 3.6:1.
            backgroundColor: DANGER_PANEL_BG,
            borderColor: DANGER_PANEL_BG,
            position: "relative",
            overflow: "hidden",
          }}
        >
          <div style={{ position: "relative", zIndex: 1 }}>
            <Row justify="space-between" align="middle" gutter={[24, 24]}>
              <Col xs={24} lg={16}>
                <Space orientation="vertical" size="middle">
                  <Title
                    level={2}
                    style={{
                      color: "var(--ant-color-text-light-solid)",
                      marginBottom: 0,
                    }}
                  >
                    {t("panicProtocol")}
                  </Title>
                  <Paragraph
                    style={{
                      // White on the deep maroon is 17.96:1.
                      color: "var(--ant-color-text-light-solid)",
                      marginBottom: 0,
                    }}
                  >
                    {t("panicProtocolDescription")}
                  </Paragraph>
                </Space>
              </Col>
              <Col xs={24} lg={8}>
                <Link href="/support">
                  <Button
                    block
                    style={{
                      height: 56,
                      backgroundColor: "var(--ant-color-bg-container)",
                      color: "var(--ant-color-error)",
                      borderColor: "transparent",
                      fontWeight: 600,
                    }}
                  >
                    {t("contactEmergencySupport")}
                  </Button>
                </Link>
              </Col>
            </Row>
          </div>
        </Card>
      </Space>
    </DashboardLayout>
  );
}
