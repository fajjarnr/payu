'use client';

import { useState } from 'react';
import { flushSync } from 'react-dom';
import { useRouter } from '@/lib/navigation';
import { useMutation } from '@tanstack/react-query';
import { useAnimatedNumber, withViewTransition } from '@/lib/motion';
import { Building2, Mail, Phone, User, ArrowRight, ShieldCheck, CheckCircle2 } from '@/components/icons';
import { PartnerService } from '@/services/PartnerService';
import { z } from 'zod';
import { notify as toast } from '@/lib/notify';
import { Button, Card, Input, Progress, Row, Space, Typography } from 'antd';
import { useTranslations } from 'next-intl';
import { useUIStore } from '@/stores';
import {
  BRAND_PANEL_BG,
  BRAND_PANEL_FG,
  BRAND_PANEL_MUTED,
  ON_BRAND,
  ON_LIME,
} from '@/theme/tokens';
import AuthShell from '@/components/auth/AuthShell';

interface MerchantFormData {
  name: string;
  email: string;
  phone: string;
  type: string;
  publicKey?: string;
}

const buildMerchantSchema = (t: (key: string) => string) =>
  z.object({
    name: z.string().min(3, t('nameMinLength')),
    email: z.string().email(t('emailInvalid')),
    phone: z.string().min(10, t('phoneMinLength')),
    type: z.string().min(1, t('typeRequired')),
    publicKey: z.string().optional(),
  });

const labelStyle: React.CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  color: 'var(--ant-color-text-secondary)',
  textTransform: 'uppercase',
  letterSpacing: '0.1em',
};

export default function MerchantRegisterPage() {
  const router = useRouter();
  const t = useTranslations('merchantRegister');
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const merchantSchema = buildMerchantSchema(t);
  const merchantTypes = [
    { value: 'RETAIL', label: t('typeRetail'), description: t('typeRetailDescription') },
    { value: 'FOOD_BEVERAGE', label: t('typeFoodBeverage'), description: t('typeFoodBeverageDescription') },
    { value: 'TRANSPORTATION', label: t('typeTransportation'), description: t('typeTransportationDescription') },
    { value: 'MARKETPLACE', label: t('typeMarketplace'), description: t('typeMarketplaceDescription') },
    { value: 'UTILITY', label: t('typeUtility'), description: t('typeUtilityDescription') },
  ];
  const [formData, setFormData] = useState<MerchantFormData>({
    name: '',
    email: '',
    phone: '',
    type: '',
    publicKey: '',
  });
  const [errors, setErrors] = useState<Partial<Record<keyof MerchantFormData, string>>>({});
  const [registered, setRegistered] = useState(false);
  const completedFields = [
    formData.name.trim().length >= 3,
    z.string().email().safeParse(formData.email).success,
    formData.phone.trim().length >= 10,
    formData.type.length > 0,
  ].filter(Boolean).length;
  const readinessPercent = Math.round((completedFields / 4) * 100);
  const animatedReadyCount = Math.round(useAnimatedNumber(completedFields));

  const registerMutation = useMutation({
    mutationFn: (data: MerchantFormData) => PartnerService.register(data),
    onSuccess: () => {
      toast.success(t('successToast'));
      withViewTransition(() =>
        flushSync(() => setRegistered(true)),
      );
    },
    onError: () => {
      toast.error(t('errorToast'));
    }
  });

  const validateForm = (): boolean => {
    const result = merchantSchema.safeParse(formData);
    if (!result.success) {
      const newErrors: Partial<Record<keyof MerchantFormData, string>> = {};
      result.error.issues.forEach((err) => {
        if (err.path[0]) {
          newErrors[err.path[0] as keyof MerchantFormData] = err.message;
        }
      });
      setErrors(newErrors);
      return false;
    }
    setErrors({});
    return true;
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (validateForm()) {
      registerMutation.mutate(formData);
    }
  };

  const handleChange = (field: keyof MerchantFormData, value: string) => {
    setFormData(prev => ({ ...prev, [field]: value }));
    if (errors[field]) {
      setErrors(prev => ({ ...prev, [field]: undefined }));
    }
  };

  return (
    <AuthShell title={t('title')} description={t('subtitle')}>
      {registered ? (
        <div
          role="status"
          aria-live="polite"
          className="animate-receipt-unfold"
          style={{
            textAlign: 'center',
            padding: "16px 0",
            viewTransitionName: "merchant-form",
          }}
        >
          <div
            className="animate-seal-lock"
            style={{
              width: 80,
              height: 80,
              margin: "0 auto 20px",
              borderRadius: "50%",
              background: "var(--ant-color-primary-bg)",
              display: "grid",
              placeItems: "center",
            }}
          >
            <CheckCircle2
              style={{
                width: 36,
                height: 36,
                color: "var(--ant-color-primary-text)",
              }}
            />
          </div>
          <Typography.Title
            level={1}
            style={{ fontSize: 24, fontWeight: 600, margin: 0 }}
          >
            {t("successTitle")}
          </Typography.Title>
          <Typography.Text
            type="secondary"
            style={{ display: "block", marginTop: 8, marginBottom: 24 }}
          >
            {t("successSubtitle")}
          </Typography.Text>
          <Button
            type="primary"
            size="large"
            block
            onClick={() => router.push("/merchant")}
          >
            {t("continueToDashboard")}
          </Button>
        </div>
      ) : (
      <form
        onSubmit={handleSubmit}
        style={{ viewTransitionName: "merchant-form" }}
      >
        <Space orientation="vertical" size={24} style={{ width: '100%' }}>
          <div>
            <Space orientation="vertical" size={8}>
              <Typography.Title
                level={1}
                style={{ fontSize: 24, fontWeight: 600, letterSpacing: '-0.025em', margin: 0 }}
              >
                {t('formTitle')}
              </Typography.Title>
              <Typography.Text type="secondary">{t('formDescription')}</Typography.Text>
            </Space>
          </div>

          <Card
            size="small"
            style={{
              background: "var(--ant-color-primary-bg)",
              borderColor: "var(--ant-color-primary-border)",
            }}
          >
            <Row justify="space-between" align="middle" style={{ marginBottom: 8 }}>
              <Typography.Text strong style={{ fontSize: 12 }}>
                {t("readinessLabel")}
              </Typography.Text>
              <Typography.Text
                strong
                style={{
                  color: "var(--ant-color-primary-text)",
                  fontSize: 12,
                  fontVariantNumeric: "tabular-nums",
                }}
              >
                <span aria-hidden="true">
                  {t("readinessValue", {
                    done: animatedReadyCount,
                    total: 4,
                  })}
                </span>
                <span className="sr-only">
                  {t("readinessValue", {
                    done: completedFields,
                    total: 4,
                  })}
                </span>
              </Typography.Text>
            </Row>
            <Progress
              className="payu-goal-progress"
              percent={readinessPercent}
              showInfo={false}
              strokeColor="var(--ant-color-primary)"
              aria-label={t("readinessLabel")}
            />
          </Card>

          <Space orientation="vertical" size={8} style={{ width: '100%' }}>
            <label htmlFor="merchant-name" style={labelStyle}>
              {t('nameLabel')}
            </label>
            <Input
              id="merchant-name"
              autoComplete="name"
              value={formData.name}
              onChange={(e) => handleChange('name', e.target.value)}
              placeholder={t('namePlaceholder')}
              size="large"
              prefix={<User style={{ width: 20, height: 20, color: 'var(--ant-color-text-tertiary)' }} />}
              status={errors.name ? 'error' : undefined}
            />
            {errors.name && <Typography.Text type="danger">{errors.name}</Typography.Text>}
          </Space>

          <Space orientation="vertical" size={8} style={{ width: '100%' }}>
            <label htmlFor="merchant-email" style={labelStyle}>
              {t('emailLabel')}
            </label>
            <Input
              id="merchant-email"
              type="email"
              autoComplete="email"
              value={formData.email}
              onChange={(e) => handleChange('email', e.target.value)}
              placeholder={t('emailPlaceholder')}
              size="large"
              prefix={<Mail style={{ width: 20, height: 20, color: 'var(--ant-color-text-tertiary)' }} />}
              status={errors.email ? 'error' : undefined}
            />
            {errors.email && <Typography.Text type="danger">{errors.email}</Typography.Text>}
          </Space>

          <Space orientation="vertical" size={8} style={{ width: '100%' }}>
            <label htmlFor="merchant-phone" style={labelStyle}>
              {t('phoneLabel')}
            </label>
            <Input
              id="merchant-phone"
              type="tel"
              autoComplete="tel"
              value={formData.phone}
              onChange={(e) => handleChange('phone', e.target.value)}
              placeholder={t('phonePlaceholder')}
              size="large"
              prefix={<Phone style={{ width: 20, height: 20, color: 'var(--ant-color-text-tertiary)' }} />}
              status={errors.phone ? 'error' : undefined}
            />
            {errors.phone && <Typography.Text type="danger">{errors.phone}</Typography.Text>}
          </Space>

          <Space orientation="vertical" size={12} style={{ width: '100%' }}>
            <Typography.Title level={2} style={{ margin: 0 }}>{t('typeTitle')}</Typography.Title>
            {merchantTypes.map((type) => {
              const selected = formData.type === type.value;
              return (
                <button
                  key={type.value}
                  type="button"
                  className="payu-focus-ring merchant-type-option"
                  onClick={() => handleChange('type', type.value)}
                  aria-pressed={selected}
                  style={{
                    width: '100%',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'flex-start',
                    textAlign: 'left',
                    cursor: 'pointer',
                    padding: 16,
                    borderRadius: 16,
                    borderWidth: 2,
                    borderStyle: 'solid',
                    borderColor: selected ? 'var(--ant-color-primary)' : 'var(--ant-color-border)',
                    backgroundColor: selected ? 'var(--ant-color-primary-bg)' : 'var(--ant-color-bg-container)',
                  }}
                >
                  <Space orientation="vertical" size={8} style={{ width: '100%' }}>
                    <Space size={12} align="center" style={{ width: '100%', justifyContent: 'space-between' }}>
                      <Space size={12} align="center">
                        <span style={{ width: 36, height: 36, borderRadius: 12, display: 'flex', alignItems: 'center', justifyContent: 'center', backgroundColor: selected ? 'var(--ant-color-primary)' : 'var(--ant-color-fill-secondary)', flex: 'none' }}>
                          <Building2 style={{ width: 18, height: 18, color: selected ? onPrimary : 'var(--ant-color-text-tertiary)' }} />
                        </span>
                        <Typography.Text strong>{type.label}</Typography.Text>
                      </Space>
                      {selected && (
                        <CheckCircle2
                          className="animate-seal-lock"
                          style={{ width: 20, height: 20, color: 'var(--ant-color-primary-text)', flex: 'none' }}
                        />
                      )}
                    </Space>
                    <Typography.Text type="secondary">{type.description}</Typography.Text>
                  </Space>
                </button>
              );
            })}
            {errors.type && <Typography.Text type="danger">{errors.type}</Typography.Text>}
          </Space>

          <Space orientation="vertical" size={8} style={{ width: '100%' }}>
            <label htmlFor="merchant-public-key" style={labelStyle}>
              {t('publicKeyLabel')}
            </label>
            <Input.TextArea
              id="merchant-public-key"
              value={formData.publicKey}
              onChange={(e) => handleChange('publicKey', e.target.value)}
              placeholder="-----BEGIN PUBLIC KEY-----"
              rows={4}
              style={{ fontFamily: 'ui-monospace, monospace' }}
            />
            <Typography.Text type="secondary">
              {t('publicKeyHint')}
            </Typography.Text>
          </Space>

          <Card style={{ backgroundColor: BRAND_PANEL_BG, border: 'none' }} styles={{ body: { padding: 24 } }}>
            <Space orientation="vertical" size={16} style={{ width: '100%' }}>
              <Space size={12} align="center">
                <span style={{ width: 36, height: 36, backgroundColor: 'var(--ant-color-primary)', borderRadius: 12, display: 'flex', alignItems: 'center', justifyContent: 'center', flex: 'none' }}>
                  <ShieldCheck style={{ width: 18, height: 18, color: ON_BRAND }} />
                </span>
                <Typography.Title level={3} style={{ margin: 0, fontSize: 18, color: BRAND_PANEL_FG }}>{t('readyTitle')}</Typography.Title>
              </Space>
              <Typography.Text style={{ color: `color-mix(in srgb, ${BRAND_PANEL_FG} 85%, ${BRAND_PANEL_BG})` }}>
                {t('termsIntro')}{' '}
                <Typography.Text strong style={{ color: BRAND_PANEL_MUTED }}>{t('termsLink')}</Typography.Text>{' '}
                {t('termsConjunction')}{' '}
                <Typography.Text strong style={{ color: BRAND_PANEL_MUTED }}>{t('privacyLink')}</Typography.Text>{' '}
                {t('termsPayU')}
              </Typography.Text>
              <Button
                type="primary"
                htmlType="submit"
                loading={registerMutation.isPending}
                size="large"
                block
                style={{ height: 48, fontWeight: 600, fontSize: 16 }}
                icon={!registerMutation.isPending ? <ArrowRight style={{ width: 16, height: 16 }} /> : undefined}
              >
                {registerMutation.isPending ? t('submitting') : t('submit')}
              </Button>
            </Space>
          </Card>
        </Space>
      </form>
      )}

      <div style={{ textAlign: 'center', marginTop: 24 }}>
        <Button type="link" onClick={() => router.push('/merchant')}>
          {t('backToDashboard')}
        </Button>
      </div>
    </AuthShell>
  );
}
