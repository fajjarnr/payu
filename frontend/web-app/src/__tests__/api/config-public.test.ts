import { afterEach, describe, expect, it } from "vitest";
import { GET } from "../../app/api/config/public/route";

const originalIssuer = process.env.OIDC_ISSUER;

afterEach(() => {
  if (originalIssuer === undefined) delete process.env.OIDC_ISSUER;
  else process.env.OIDC_ISSUER = originalIssuer;
});

describe("public runtime config route", () => {
  it("exposes the deployment OIDC issuer without caching", async () => {
    process.env.OIDC_ISSUER = "https://sso-dev.example.test/realms/payu";

    const response = await GET();
    const body = await response.json();

    expect(response.status).toBe(200);
    expect(response.headers.get("Cache-Control")).toContain("no-store");
    expect(body).toEqual({ oidcIssuer: "https://sso-dev.example.test/realms/payu" });
  });

  it("returns null when the issuer is not configured", async () => {
    delete process.env.OIDC_ISSUER;

    const response = await GET();

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ oidcIssuer: null });
  });
});
