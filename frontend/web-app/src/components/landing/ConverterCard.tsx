"use client";

import { useTranslations } from "next-intl";
import { Link } from "@/lib/navigation";
import { ArrowRightLeft } from "@/components/icons";
import { Button, Card, Flex, Input } from "antd";
import { useState } from "react";

/** Demo rate used by the hero simulation; the live converter is /exchange. */
const DEMO_RATE = 16_250;

type Direction = "usdToIdr" | "idrToUsd";

const idr = new Intl.NumberFormat("id-ID");

function formatMoney(currency: string, value: number): string {
  return currency === "USD" ? value.toLocaleString("en-US") : `Rp ${idr.format(value)}`;
}
/**
 * Hero converter card (`mkt-converter` in figcraft/web/index.html): white
 * card on the hero band, two currency fields with a swap control.
 * The ONLY interactive leaf in the hero - amounts are demo-local state;
 * the real converter lives on /exchange.
 */
export function ConverterCard() {
  const t = useTranslations("landing");
  const [direction, setDirection] = useState<Direction>("usdToIdr");
  const [amount, setAmount] = useState("1000");

  const input = Number.parseInt(amount.replace(/\D/g, ""), 10) || 0;
  const output = direction === "usdToIdr" ? input * DEMO_RATE : Math.floor(input / DEMO_RATE);

  const fromCurrency = direction === "usdToIdr" ? "USD" : "IDR";
  const toCurrency = direction === "usdToIdr" ? "IDR" : "USD";
  const fromFlag = direction === "usdToIdr" ? "🇺🇸" : "🇮🇩";
  const toFlag = direction === "usdToIdr" ? "🇮🇩" : "🇺🇸";

  return (
    <Card
      aria-label={t("converter.title")}
      style={{
        borderRadius: 24,
        boxShadow: "0 34px 80px -34px rgba(4, 46, 24, 0.38)",
        textAlign: "left",
      }}
      styles={{ body: { padding: 20 } }}
    >
      <Flex align="center" justify="space-between" gap={12} style={{ marginBottom: 14 }}>
        <span style={{ fontSize: 14, fontWeight: 600 }}>{t("converter.title")}</span>
        <span style={{ fontSize: 14, color: "var(--ant-color-text-secondary)", fontVariantNumeric: "tabular-nums" }}>
          {t("converter.rate")}
        </span>
      </Flex>

      <div style={{ position: "relative", display: "flex", flexDirection: "column", gap: 8 }}>
        <label
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 12,
            padding: "10px 14px",
            border: "1px solid var(--ant-color-border)",
            borderRadius: 16,
            background: "var(--ant-color-bg-container)",
          }}
        >
          <span style={{ minWidth: 0, flex: 1 }}>
            <span style={{ display: "block", fontSize: 12, fontWeight: 600, color: "var(--ant-color-text-secondary)" }}>
              {t("converter.from")}
            </span>
            <Input
              aria-label={t("converter.from")}
              inputMode="decimal"
              value={formatMoney(fromCurrency, input)}
              onChange={(e) => setAmount(e.target.value)}
              variant="borderless"
              style={{ padding: 0, fontSize: 20, fontWeight: 600 }}
            />
          </span>
          <span style={{ display: "inline-flex", alignItems: "center", gap: 6, fontWeight: 600, fontSize: 14 }}>
            <span aria-hidden="true">{fromFlag}</span> {fromCurrency}
          </span>
        </label>

        <Button
          type="default"
          aria-label={t("converter.swap")}
          onClick={() => setDirection((d) => (d === "usdToIdr" ? "idrToUsd" : "usdToIdr"))}
          icon={<ArrowRightLeft />}
          style={{
            position: "absolute",
            left: "50%",
            top: "50%",
            transform: "translate(-50%, -50%)",
            zIndex: 2,
            width: 36,
            height: 36,
            borderRadius: 9999,
          }}
        />

        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 12,
            padding: "10px 14px",
            border: "1px solid var(--ant-color-border)",
            borderRadius: 16,
            background: "var(--ant-color-fill-quaternary)",
          }}
        >
          <span style={{ minWidth: 0, flex: 1 }}>
            <span style={{ display: "block", fontSize: 12, fontWeight: 600, color: "var(--ant-color-text-secondary)" }}>
              {t("converter.to")}
            </span>
            <span
              aria-live="polite"
              style={{ display: "block", fontSize: 20, fontWeight: 600, fontVariantNumeric: "tabular-nums" }}
            >
              {formatMoney(toCurrency, output)}
            </span>
          </span>
          <span style={{ display: "inline-flex", alignItems: "center", gap: 6, fontWeight: 600, fontSize: 14 }}>
            <span aria-hidden="true">{toFlag}</span> {toCurrency}
          </span>
        </div>
      </div>

      <Flex align="center" justify="space-between" gap={12} style={{ marginTop: 12 }}>
        <span style={{ fontSize: 12, color: "var(--ant-color-text-tertiary)" }}>{t("converter.foot")}</span>
        <Link href="/exchange" style={{ textDecoration: "none" }}>
          <Button size="small">{t("converter.check")}</Button>
        </Link>
      </Flex>
    </Card>
  );
}
