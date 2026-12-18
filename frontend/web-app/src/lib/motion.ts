"use client";

import { useEffect, useRef, useState } from "react";

export function prefersReducedMotion(): boolean {
  return (
    typeof window !== "undefined" &&
    window.matchMedia("(prefers-reduced-motion: reduce)").matches
  );
}

type TransitionDocument = Document & {
  startViewTransition?: (update: () => void) => unknown;
};

/** Run a state update inside a same-document View Transition when supported. */
export function withViewTransition(update: () => void): void {
  const doc = typeof document === "undefined" ? null : (document as TransitionDocument);
  if (!doc?.startViewTransition || prefersReducedMotion()) {
    update();
    return;
  }
  doc.startViewTransition(update);
}

/** Ease a numeric display toward its target with exponential ease-out on rAF. */
export function useAnimatedNumber(target: number, duration = 360): number {
  const [value, setValue] = useState(target);
  const currentRef = useRef(target);

  useEffect(() => {
    if (prefersReducedMotion()) {
      currentRef.current = target;
      const frame = requestAnimationFrame(() => setValue(target));
      return () => cancelAnimationFrame(frame);
    }
    const from = currentRef.current;
    if (from === target) return;
    const start = performance.now();
    let frame = 0;
    const tick = (now: number) => {
      const progress = Math.min((now - start) / duration, 1);
      const eased = 1 - Math.pow(1 - progress, 4);
      const next = from + (target - from) * eased;
      currentRef.current = next;
      setValue(next);
      if (progress < 1) frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [target, duration]);

  return value;
}

function parseScaledMoney(value: string): bigint {
  const unsigned = value.trim().replace(/^-/, "");
  const [whole = "0", fraction = ""] = unsigned.split(".");
  const digits = (whole.replace(/\D/g, "") || "0") + (fraction.replace(/\D/g, "") + "0000").slice(0, 4);
  const scaled = BigInt(digits);
  return value.trim().startsWith("-") ? -scaled : scaled;
}

function formatScaledMoney(scaled: bigint): string {
  const zero = BigInt(0);
  const negative = scaled < zero;
  const abs = (negative ? -scaled : scaled).toString().padStart(5, "0");
  return `${negative ? "-" : ""}${abs.slice(0, -4)}.${abs.slice(-4)}`;
}

/** Ease a canonical Money display string (BigInt scaling, no float) toward its target. */
export function useAnimatedMoney(
  target: string,
  { duration = 600, fromZero = false }: { duration?: number; fromZero?: boolean } = {},
): string {
  const [value, setValue] = useState(() =>
    fromZero ? "0.0000" : formatScaledMoney(parseScaledMoney(target)),
  );
  const currentRef = useRef<bigint>(fromZero ? BigInt(0) : parseScaledMoney(target));

  useEffect(() => {
    const to = parseScaledMoney(target);
    const from = currentRef.current;
    if (from === to) return;
    if (prefersReducedMotion()) {
      currentRef.current = to;
      const frame = requestAnimationFrame(() => setValue(formatScaledMoney(to)));
      return () => cancelAnimationFrame(frame);
    }
    const start = performance.now();
    let frame = 0;
    const tick = (now: number) => {
      const progress = Math.min((now - start) / duration, 1);
      const eased = 1 - Math.pow(1 - progress, 4);
      const scale = BigInt(10_000);
      const next = from + ((to - from) * BigInt(Math.round(eased * 10_000))) / scale;
      currentRef.current = next;
      setValue(formatScaledMoney(next));
      if (progress < 1) frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [target, duration]);

  return value;
}
