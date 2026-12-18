"use client";

import { useEffect, useRef } from "react";

/** Sticky progress bar for long legal/read surfaces inside the app scroll pane. */
export default function ReadingProgress() {
  const barRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const scroller = document.getElementById("main-content");
    if (!scroller) return;
    let frame = 0;
    const update = () => {
      frame = 0;
      const max = scroller.scrollHeight - scroller.clientHeight;
      const progress = max > 0 ? Math.min(1, Math.max(0, scroller.scrollTop / max)) : 0;
      if (barRef.current) {
        barRef.current.style.transform = `scaleX(${progress})`;
      }
    };
    const onScroll = () => {
      if (!frame) frame = requestAnimationFrame(update);
    };
    update();
    scroller.addEventListener("scroll", onScroll, { passive: true });
    window.addEventListener("resize", onScroll);
    return () => {
      if (frame) cancelAnimationFrame(frame);
      scroller.removeEventListener("scroll", onScroll);
      window.removeEventListener("resize", onScroll);
    };
  }, []);

  return (
    <div
      aria-hidden="true"
      style={{
        position: "sticky",
        top: 0,
        zIndex: 5,
        height: 4,
        borderRadius: 999,
        background: "var(--ant-color-fill-tertiary)",
        overflow: "hidden",
        marginBottom: 12,
      }}
    >
      <div
        ref={barRef}
        style={{
          height: "100%",
          width: "100%",
          background: "var(--ant-color-primary)",
          transformOrigin: "left center",
          transform: "scaleX(0)",
        }}
      />
    </div>
  );
}
