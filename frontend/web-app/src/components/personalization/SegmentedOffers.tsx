"use client";

import React, { useState } from "react";
import { flushSync } from "react-dom";
import { withViewTransition } from "@/lib/motion";
import { Button, Card, Divider, Flex, Modal, Progress, Skeleton, Space, Tag, Typography, theme } from "antd";
import {
  Gift,
  Percent,
  Coins,
  Zap,
  Ticket,
  ChevronRight,
  Copy,
  CheckCircle2,
} from "@/components/icons";
import { useSegmentedOffers } from "@/hooks/useSegmentedOffers";
import { useAuthStore } from "@/stores";
import clsx from "clsx";
import { formatCurrency, formatCurrencyWithoutSymbol } from "@/lib/currency";
import type { SegmentedOffer } from "@/services/SegmentationService";

interface SegmentedOffersProps {
  className?: string;
  maxOffers?: number;
}

const OFFER_ICONS = {
  CASHBACK: Coins,
  DISCOUNT: Percent,
  REWARD_POINTS: Gift,
  FREE_TRANSFER: Zap,
  BONUS_INTEREST: Ticket,
};


export default function SegmentedOffers({
  className,
  maxOffers = 3,
}: SegmentedOffersProps) {
  const user = useAuthStore((state) => state.user);
  const { offers, isLoading, error } = useSegmentedOffers(
    user?.id,
    0,
    maxOffers,
  );

  if (isLoading) {
    return (
      <div className={clsx("space-y-4", className)}>
        <Skeleton
          title={false}
          paragraph={false}
          active
          style={{ height: 192, borderRadius: 24 }}
        />
      </div>
    );
  }

  if (error || !offers || offers.length === 0) {
    return null;
  }

  return (
    <Space orientation="vertical" size={16} style={{ width: "100%" }} className={className}>
      <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
        <div>
          <Typography.Title level={4} style={{ margin: 0 }}>
            Penawaran Spesial Untuk Anda
          </Typography.Title>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            Berdasarkan status akun Anda
          </Typography.Text>
        </div>
        <Tag key={offers.length} className="animate-amount-settle" color="success" style={{ marginInlineEnd: 0 }}>
          {offers.length} Tersedia
        </Tag>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
        {offers.slice(0, maxOffers).map((offer) => (
          <OfferCard key={offer.id} offer={offer} />
        ))}
      </div>
    </Space>
  );
}

interface OfferCardProps {
  offer: SegmentedOffer;
}

function OfferCard({ offer }: OfferCardProps) {
  const { token } = theme.useToken();
  const [detailOpen, setDetailOpen] = useState(false);
  const [copiedCode, setCopiedCode] = useState<string | null>(null);
  const Icon = OFFER_ICONS[offer.offerType] || Gift;

  const openDetail = () =>
    withViewTransition(() => flushSync(() => setDetailOpen(true)));
  const closeDetail = () =>
    withViewTransition(() => flushSync(() => setDetailOpen(false)));

  const copyPromoCode = async () => {
    if (!offer.promoCode) return;
    try {
      await navigator.clipboard.writeText(offer.promoCode);
      withViewTransition(() => flushSync(() => setCopiedCode(offer.promoCode ?? null)));
      const copied = offer.promoCode;
      window.setTimeout(
        () => setCopiedCode((current) => (current === copied ? null : current)),
        1800,
      );
    } catch {
      // Clipboard unavailable: code stays visible for manual copy.
    }
  };

  const formatValue = () => {
    if (offer.percentage) {
      return `${offer.percentage}%`;
    }
    if (offer.currency && offer.value) {
      return formatCurrency(offer.value, { symbol: offer.currency });
    }
    if (offer.value) {
      return formatCurrencyWithoutSymbol(offer.value);
    }
    return "Special";
  };

  const isValid = new Date(offer.validUntil) > new Date();
  const formatDate = (value: string) =>
    new Date(value).toLocaleDateString("id-ID", {
      day: "numeric",
      month: "long",
      year: "numeric",
    });
  const validityPercent = Math.max(
    0,
    Math.min(
      100,
      ((new Date(offer.validUntil).getTime() - new Date().getTime()) /
        (new Date(offer.validUntil).getTime() -
          new Date(offer.validFrom).getTime())) *
        100,
    ),
  );
  return (
    <Card
      className="payu-participant-row"
      style={{ borderRadius: 24, height: "100%", boxShadow: 'none', viewTransitionName: `segmented-offer-${offer.id}` }}
    >
      <Space orientation="vertical" size={12} style={{ width: "100%" }}>
        <div style={{ display: "flex", alignItems: "flex-start", justifyContent: "space-between" }}>
          <div
            style={{
              height: 48,
              width: 48,
              borderRadius: 12,
              backgroundColor: token.colorPrimaryBg,
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
            }}
          >
            <Icon style={{ height: 24, width: 24, color: token.colorPrimaryText }} aria-hidden="true" />
          </div>

          {offer.promoCode && (
            <Tag style={{ fontFamily: "monospace", fontWeight: 600, marginInlineEnd: 0, borderRadius: 9999 }}>
              {offer.promoCode}
            </Tag>
          )}
        </div>

        <Typography.Title level={5} style={{ margin: 0 }} ellipsis={{ rows: 2 }}>
          {offer.title}
        </Typography.Title>

        <Typography.Paragraph type="secondary" style={{ margin: 0, minHeight: 40 }} ellipsis={{ rows: 2 }}>
          {offer.description}
        </Typography.Paragraph>

        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            paddingTop: 16,
            borderTop: `1px solid ${token.colorBorderSecondary}`,
          }}
        >
          <div>
            <Typography.Text type="secondary" style={{ fontSize: 12, display: "block" }}>
              {offer.offerType.replace("_", " ")}
            </Typography.Text>
            <Typography.Text strong style={{ fontSize: 18, color: token.colorPrimaryText }}>
              {formatValue()}
            </Typography.Text>
          </div>

          <Button
            type="primary"
            shape="circle"
            disabled={!isValid}
            aria-label="Lihat selengkapnya"
            onClick={openDetail}
            icon={<ChevronRight style={{ height: 20, width: 20 }} aria-hidden="true" />}
            style={{ minHeight: 44, minWidth: 44 }}
          />
        </div>

        {offer.minTransaction && (
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            Min. transaksi: {formatCurrency(offer.minTransaction)}
          </Typography.Text>
        )}

        <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
          <Progress
            className="payu-goal-progress"
            percent={validityPercent}
            showInfo={false}
            strokeColor={token.colorPrimary}
            railColor={token.colorFillSecondary}
            style={{ flex: 1 }}
          />
          <Typography.Text
            strong
            style={{
              fontSize: 12,
              color: isValid ? token.colorPrimaryText : token.colorErrorText,
            }}
          >
            {isValid ? "Berlaku" : "Kedaluwarsa"}
          </Typography.Text>
        </div>
      </Space>
      <Modal
        open={detailOpen}
        onCancel={closeDetail}
        footer={null}
        centered
        width={512}
        title={
          <Space size={10}>
            <Icon style={{ height: 20, width: 20, color: token.colorPrimaryText }} aria-hidden="true" />
            <span>{offer.title}</span>
          </Space>
        }
        styles={{ container: { borderRadius: 24 } }}
      >
        <Space orientation="vertical" size={16} style={{ width: "100%" }}>
          <Typography.Paragraph type="secondary" style={{ margin: 0 }}>
            {offer.description}
          </Typography.Paragraph>
          <Flex justify="space-between" align="center">
            <Typography.Text type="secondary">Nilai penawaran</Typography.Text>
            <Typography.Text strong style={{ color: token.colorPrimaryText }}>
              {formatValue()}
            </Typography.Text>
          </Flex>
          <Flex justify="space-between" align="center">
            <Typography.Text type="secondary">Masa berlaku</Typography.Text>
            <Typography.Text style={{ textAlign: "right" }}>
              {formatDate(offer.validFrom)} - {formatDate(offer.validUntil)}
            </Typography.Text>
          </Flex>
          {offer.minTransaction && (
            <Flex justify="space-between" align="center">
              <Typography.Text type="secondary">Min. transaksi</Typography.Text>
              <Typography.Text>{formatCurrency(offer.minTransaction)}</Typography.Text>
            </Flex>
          )}
          {offer.promoCode && (
            <Flex justify="space-between" align="center" gap={12}>
              <Typography.Text type="secondary">Kode promo</Typography.Text>
              <Space size={8}>
                <Tag style={{ fontFamily: "monospace", fontWeight: 600, marginInlineEnd: 0 }}>
                  {offer.promoCode}
                </Tag>
                <Button
                  size="small"
                  onClick={copyPromoCode}
                  aria-label={
                    copiedCode === offer.promoCode
                      ? "Kode promo tersalin"
                      : `Salin kode promo ${offer.promoCode}`
                  }
                  icon={
                    copiedCode === offer.promoCode ? (
                      <span className="animate-seal-lock" style={{ display: "inline-flex" }}>
                        <CheckCircle2 style={{ width: 16, height: 16 }} aria-hidden="true" />
                      </span>
                    ) : (
                      <Copy style={{ width: 16, height: 16 }} aria-hidden="true" />
                    )
                  }
                >
                  {copiedCode === offer.promoCode ? "Tersalin" : "Salin"}
                </Button>
              </Space>
            </Flex>
          )}
          {offer.terms?.length > 0 && (
            <>
              <Divider style={{ margin: "4px 0" }} />
              <div>
                <Typography.Text strong style={{ display: "block", marginBottom: 8 }}>
                  Syarat dan ketentuan
                </Typography.Text>
                <ul style={{ margin: 0, paddingLeft: 20 }}>
                  {offer.terms.map((term, index) => (
                    <li key={index} style={{ marginBottom: 4 }}>
                      <Typography.Text type="secondary">{term}</Typography.Text>
                    </li>
                  ))}
                </ul>
              </div>
            </>
          )}
          <Button type="primary" block onClick={closeDetail}>
            Tutup
          </Button>
        </Space>
      </Modal>
    </Card>
  );
}
