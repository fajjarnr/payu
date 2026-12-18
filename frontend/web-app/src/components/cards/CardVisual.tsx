"use client";

import { useEffect, useRef, type PointerEvent } from "react";
import { Flex, Space, Typography } from "antd";
import { ShieldCheck } from "@/components/icons";
import { CARD_ART_GRADIENT, ON_BRAND } from "@/theme/tokens";
import { prefersReducedMotion } from "@/lib/motion";

interface CardVisualProps {
  number: string;
  last4: string;
  holder: string;
  expiry: string;
  cardType: string;
  showFullDetails: boolean;
  frozen: boolean;
  flipped: boolean;
  ownerLabel: string;
  expiryLabel: string;
  backTitle: string;
}

export default function CardVisual({
  number,
  last4,
  holder,
  expiry,
  cardType,
  showFullDetails,
  frozen,
  flipped,
  ownerLabel,
  expiryLabel,
  backTitle,
}: CardVisualProps) {
  const tiltRef = useRef<HTMLDivElement>(null);
  const frameRef = useRef(0);
  const targetRef = useRef({ x: 0, y: 0 });
  const currentRef = useRef({ x: 0, y: 0 });

  useEffect(() => () => cancelAnimationFrame(frameRef.current), []);

  const runSpring = () => {
    cancelAnimationFrame(frameRef.current);
    const step = () => {
      const cur = currentRef.current;
      cur.x += (targetRef.current.x - cur.x) * 0.16;
      cur.y += (targetRef.current.y - cur.y) * 0.16;
      if (tiltRef.current) {
        tiltRef.current.style.transform = `rotateX(${cur.x.toFixed(3)}deg) rotateY(${cur.y.toFixed(3)}deg)`;
      }
      const remainingX = Math.abs(targetRef.current.x - cur.x);
      const remainingY = Math.abs(targetRef.current.y - cur.y);
      if (remainingX > 0.03 || remainingY > 0.03) {
        frameRef.current = requestAnimationFrame(step);
      } else {
        cur.x = targetRef.current.x;
        cur.y = targetRef.current.y;
      }
    };
    frameRef.current = requestAnimationFrame(step);
  };

  const handlePointerMove = (event: PointerEvent<HTMLDivElement>) => {
    if (event.pointerType !== "mouse" || prefersReducedMotion()) return;
    const rect = event.currentTarget.getBoundingClientRect();
    const px = (event.clientX - rect.left) / rect.width - 0.5;
    const py = (event.clientY - rect.top) / rect.height - 0.5;
    targetRef.current = { x: -py * 10, y: px * 12 };
    runSpring();
  };

  const handlePointerLeave = () => {
    if (prefersReducedMotion()) return;
    targetRef.current = { x: 0, y: 0 };
    runSpring();
  };

  const faceClass = frozen ? "payu-card-face payu-card-face--frozen" : "payu-card-face";

  return (
    <div style={{ perspective: 1200 }}>
      <div
        ref={tiltRef}
        onPointerMove={handlePointerMove}
        onPointerLeave={handlePointerLeave}
        onPointerCancel={handlePointerLeave}
        style={{ willChange: "transform", transformStyle: "preserve-3d" }}
      >
        <div
          className="payu-card-flip"
          style={{
            position: "relative",
            width: "100%",
            aspectRatio: "1.586 / 1",
            transform: flipped ? "rotateY(180deg)" : undefined,
          }}
        >
          <div
            aria-hidden={flipped}
            className={faceClass}
            style={{
              position: "absolute",
              inset: 0,
              borderRadius: 24,
              background: CARD_ART_GRADIENT,
              overflow: "hidden",
              backfaceVisibility: "hidden",
            }}
          >
            <Flex
              vertical
              justify="space-between"
              style={{ height: "100%", padding: 24, color: ON_BRAND, position: "relative", zIndex: 1 }}
            >
              <Flex justify="space-between" align="flex-start">
                <Flex align="center" gap={8}>
                  <span aria-hidden="true" style={{ fontWeight: 700, fontSize: 20 }}>
                    U
                  </span>
                  <Typography.Text style={{ color: ON_BRAND, fontSize: 18, fontWeight: 600 }}>
                    PayU
                  </Typography.Text>
                </Flex>
                <Typography.Text style={{ color: ON_BRAND, fontSize: 12, fontWeight: 600 }}>
                  {cardType}
                </Typography.Text>
              </Flex>
              <Typography.Text
                style={{
                  color: ON_BRAND,
                  fontSize: 20,
                  fontWeight: 700,
                  letterSpacing: "0.2em",
                  fontVariantNumeric: "tabular-nums",
                }}
              >
                {showFullDetails ? number : `•••• •••• •••• ${last4}`}
              </Typography.Text>
              <Flex justify="space-between" align="flex-end">
                <Space orientation="vertical" size={0}>
                  <Typography.Text style={{ color: ON_BRAND, fontSize: 10, textTransform: "uppercase" }}>
                    {ownerLabel}
                  </Typography.Text>
                  <Typography.Text
                    style={{ color: ON_BRAND, fontSize: 12, fontWeight: 600, textTransform: "uppercase" }}
                  >
                    {holder}
                  </Typography.Text>
                </Space>
                <Space orientation="vertical" size={0} align="end">
                  <Typography.Text style={{ color: ON_BRAND, fontSize: 10, textTransform: "uppercase" }}>
                    {expiryLabel}
                  </Typography.Text>
                  <Typography.Text style={{ color: ON_BRAND, fontSize: 12, fontWeight: 600 }}>
                    {expiry}
                  </Typography.Text>
                </Space>
              </Flex>
            </Flex>
            {frozen && <span className="payu-frost" aria-hidden="true" />}
          </div>

          <div
            aria-hidden={!flipped}
            className={faceClass}
            style={{
              position: "absolute",
              inset: 0,
              borderRadius: 24,
              background: CARD_ART_GRADIENT,
              overflow: "hidden",
              backfaceVisibility: "hidden",
              transform: "rotateY(180deg)",
            }}
          >
            <Flex
              vertical
              justify="space-between"
              style={{ height: "100%", padding: 24, color: ON_BRAND, position: "relative", zIndex: 1 }}
            >
              <Flex justify="space-between" align="flex-start">
                <Typography.Text style={{ color: ON_BRAND, fontSize: 18, fontWeight: 600 }}>
                  PayU
                </Typography.Text>
                <Typography.Text style={{ color: ON_BRAND, fontSize: 12, fontWeight: 600 }}>
                  {cardType}
                </Typography.Text>
              </Flex>
              <Flex align="center" gap={12}>
                <ShieldCheck aria-hidden="true" style={{ width: 28, height: 28, color: ON_BRAND }} />
                <Typography.Text style={{ color: ON_BRAND, fontSize: 14, fontWeight: 600 }}>
                  {backTitle}
                </Typography.Text>
              </Flex>
              <Flex justify="space-between" align="flex-end">
                <Typography.Text
                  style={{
                    color: ON_BRAND,
                    fontSize: 14,
                    fontWeight: 600,
                    letterSpacing: "0.15em",
                    fontVariantNumeric: "tabular-nums",
                  }}
                >
                  {`•••• ${last4}`}
                </Typography.Text>
                <Typography.Text style={{ color: ON_BRAND, fontSize: 12, fontWeight: 600 }}>
                  {expiry}
                </Typography.Text>
              </Flex>
            </Flex>
            {frozen && <span className="payu-frost" aria-hidden="true" />}
          </div>
        </div>
      </div>
    </div>
  );
}
