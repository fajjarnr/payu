"use client";

import { useTranslations } from "next-intl";
import { ArrowRightLeft } from "@/components/icons";
import { LIME_ACCENT } from "@/theme/tokens";
import { Button, Card, Flex, Input } from "antd";
import { useRef, useState } from "react";
import { flushSync } from "react-dom";
import { prefersReducedMotion, useAnimatedNumber, withViewTransition } from "@/lib/motion";
import { createLocaleHref } from "@/lib/navigation";

/** Demo rate used by the hero simulation; the live converter is /exchange. */
const DEMO_RATE = 16_250;

// figcraft `--line-strong` and `--surface-3`, derived from theme colours.
const HAIRLINE = "color-mix(in srgb, var(--ant-color-text) 25%, transparent)";
const FIELD_BG = "color-mix(in srgb, var(--ant-color-bg-layout) 55%, var(--ant-color-bg-container))";

type Direction = "usdToIdr" | "idrToUsd";

const idr = new Intl.NumberFormat("id-ID");

function formatMoney(currency: string, value: number): string {
  return currency === "IDR" ? `Rp ${idr.format(value)}` : idr.format(value);
}

const arrowSvg = (
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" style={{ width: 14, height: 14 }}>
    <path d="M5 12h14" />
    <path d="m13 6 6 6-6 6" />
  </svg>
);
/**
 * Hero converter card (`mkt-converter` in figcraft/web/index.html): tinted
 * fields, pill currency chips, circular swap, lime `Cek kurs →` pill.
 * The ONLY interactive leaf in the hero - amounts are demo-local state;
 * the real converter lives on /exchange.
 */
export function ConverterCard() {
  const t = useTranslations("landing");
  const [direction, setDirection] = useState<Direction>("usdToIdr");
  const [amount, setAmount] = useState("1000");

  const input = Number.parseInt(amount.replace(/\D/g, ""), 10) || 0;
  const output = direction === "usdToIdr" ? input * DEMO_RATE : Math.floor(input / DEMO_RATE);
  const animatedOutput = Math.round(useAnimatedNumber(output));
  const swapButtonRef = useRef<HTMLButtonElement>(null);

  const fromCurrency = direction === "usdToIdr" ? "USD" : "IDR";
  const toCurrency = direction === "usdToIdr" ? "IDR" : "USD";

  const handleSwap = () => {
    if (!prefersReducedMotion()) {
      swapButtonRef.current?.animate(
        [
          { transform: "translateY(-50%) scale(0.86)" },
          { transform: "translateY(-50%) scale(1.08)", offset: 0.55 },
          { transform: "translateY(-50%) scale(1)" },
        ],
        { duration: 420, easing: "cubic-bezier(0.16, 1, 0.3, 1)" },
      );
    }
    withViewTransition(() => {
      flushSync(() => setDirection((d) => (d === "usdToIdr" ? "idrToUsd" : "usdToIdr")));
    });
  };

  return (
    <Card
      aria-label={t("converter.title")}
      style={{
        borderRadius: 24,
        border: `1px solid ${HAIRLINE}`,
        boxShadow: "0 34px 80px -34px rgba(4, 46, 24, 0.38)",
        textAlign: "left",
      }}
      styles={{ body: { padding: 20 } }}
    >
      <style>{`
        .payu-conv-field:focus-within {
          border-color: var(--ant-color-primary-hover);
          background: var(--ant-color-bg-container);
        }
      `}</style>
      <Flex align="center" justify="space-between" gap={12} style={{ marginBottom: 14 }}>
        <span style={{ fontSize: 13, fontWeight: 600 }}>{t("converter.title")}</span>
        <span style={{ fontSize: 13, color: "var(--ant-color-text-secondary)", fontVariantNumeric: "tabular-nums" }}>
          {t("converter.rate")}
        </span>
      </Flex>

      <div style={{ position: "relative", display: "flex", flexDirection: "column", gap: 8 }}>
        <label
          className="payu-conv-field"
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 12,
            padding: "12px 14px",
            border: "1px solid transparent",
            borderRadius: 12,
            background: FIELD_BG,
            viewTransitionName: `payu-conv-${fromCurrency}`,
          }}
        >
          <span style={{ minWidth: 0, flex: 1 }}>
            <span style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--ant-color-text-secondary)" }}>
              {t("converter.from")}
            </span>
            <Input
              aria-label={t("converter.from")}
              inputMode="decimal"
              value={formatMoney(fromCurrency, input)}
              onChange={(e) => setAmount(e.target.value)}
              variant="borderless"
              style={{ padding: 0, fontSize: 22, fontWeight: 600, letterSpacing: "-0.03em", fontVariantNumeric: "tabular-nums" }}
            />
          </span>
          <span
            style={{
              display: "inline-flex",
              alignItems: "center",
              gap: 6,
              height: 36,
              flex: "none",
              padding: "0 12px",
              borderRadius: 9999,
              border: `1px solid ${HAIRLINE}`,
              background: "var(--ant-color-bg-container)",
              fontSize: 13,
              fontWeight: 600,
            }}
          >
            {fromCurrency}
          </span>
        </label>

        <button
          ref={swapButtonRef}
          type="button"
          className="payu-focus-ring"
          aria-label={t("converter.swap")}
          onClick={handleSwap}
          style={{
            position: "absolute",
            right: 12,
            top: "50%",
            transform: "translateY(-50%)",
            display: "grid",
            placeItems: "center",
            zIndex: 2,
            width: 44,
            height: 44,
            borderRadius: 9999,
            background: "var(--ant-color-primary)",
            color: LIME_ACCENT,
            border: "3px solid var(--ant-color-bg-container)",
            cursor: "pointer",
          }}
        >
          <ArrowRightLeft style={{ fontSize: 16 }} />
        </button>

        <div
          className="payu-conv-field"
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 12,
            padding: "12px 14px",
            border: "1px solid transparent",
            borderRadius: 12,
            background: FIELD_BG,
            viewTransitionName: `payu-conv-${toCurrency}`,
          }}
        >
          <span style={{ minWidth: 0, flex: 1 }}>
            <span style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--ant-color-text-secondary)" }}>
              {t("converter.to")}
            </span>
            <span
              aria-hidden="true"
              style={{ display: "block", fontSize: 22, fontWeight: 600, letterSpacing: "-0.03em", fontVariantNumeric: "tabular-nums" }}
            >
              {formatMoney(toCurrency, animatedOutput)}
            </span>
            <span className="sr-only" aria-live="polite">
              {formatMoney(toCurrency, output)}
            </span>
          </span>
          <span
            style={{
              display: "inline-flex",
              alignItems: "center",
              gap: 6,
              height: 36,
              flex: "none",
              padding: "0 12px",
              borderRadius: 9999,
              border: `1px solid ${HAIRLINE}`,
              background: "var(--ant-color-bg-container)",
              fontSize: 13,
              fontWeight: 600,
            }}
          >
            {toCurrency}
          </span>
        </div>
      </div>

      <Flex align="center" justify="space-between" gap={12} style={{ marginTop: 12 }}>
        <span style={{ fontSize: 13, color: "var(--ant-color-text-secondary)" }}>{t("converter.foot")}</span>
        <Button
          href={createLocaleHref("/exchange")}
          size="small"
          style={{
            height: 44,
            padding: "0 14px",
            borderRadius: 9999,
            background: "var(--ant-color-primary-bg)",
            borderColor: "transparent",
            color: "var(--ant-color-primary-text)",
            fontWeight: 600,
            fontSize: 13,
          }}
        >
          <span style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
            {t("converter.check")}
            {arrowSvg}
          </span>
        </Button>
      </Flex>
    </Card>
  );
}
