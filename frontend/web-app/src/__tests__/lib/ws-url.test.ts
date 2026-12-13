import { describe, expect, it } from "vitest";
import { normalizeWsUrl } from "@/lib/ws-url";

describe("normalizeWsUrl", () => {
  it("accepts a plain wss origin", () => {
    expect(normalizeWsUrl("wss://ws.example.com")).toBe("wss://ws.example.com");
  });

  it("trims all trailing slashes", () => {
    expect(normalizeWsUrl("wss://ws.example.com///")).toBe("wss://ws.example.com");
  });

  it("accepts an explicit port", () => {
    expect(normalizeWsUrl("wss://ws.example.com:8443//")).toBe("wss://ws.example.com:8443");
  });

  it("accepts the deployed analytics-ws host shape", () => {
    expect(
      normalizeWsUrl("wss://analytics-ws.apps.cluster-qjmhz.qjmhz.sandbox404.opentlc.com"),
    ).toBe("wss://analytics-ws.apps.cluster-qjmhz.qjmhz.sandbox404.opentlc.com");
  });

  it.each([
    "",
    undefined,
    "https://ws.example.com",
    "wss://*",
    "wss://ws.example.com evil.com",
    "wss://ws.example.com;evil",
    "wss://ws.example.com/ws",
    "wss://user@ws.example.com",
    "WSS://ws.example.com",
  ])("rejects malformed value %j", (value) => {
    expect(normalizeWsUrl(value)).toBeUndefined();
  });
});
