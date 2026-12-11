import { afterEach, describe, expect, it, vi } from "vitest";
import { generateUUID } from "@/lib/utils";

const UUID_SHAPE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

describe("generateUUID", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("produces UUID-shaped keys on the primary path", () => {
    expect(generateUUID()).toMatch(UUID_SHAPE);
  });

  it("keeps UUID shape when randomUUID and getRandomValues are unavailable (loop 44 last-resort fallback)", () => {
    vi.stubGlobal("crypto", {});
    expect(generateUUID()).toMatch(UUID_SHAPE);
    expect(generateUUID()).toMatch(UUID_SHAPE);
  });

  it("keeps UUID shape when crypto is entirely undefined", () => {
    vi.stubGlobal("crypto", undefined);
    expect(generateUUID()).toMatch(UUID_SHAPE);
  });
});
