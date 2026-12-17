"use client";

import { useEffect, useState } from "react";

type PublicConfig = { oidcIssuer?: unknown };

/**
 * Resolve the OIDC issuer for public auth links. Build-time
 * NEXT_PUBLIC_OIDC_ISSUER wins when present; otherwise read the deployment's
 * runtime OIDC_ISSUER through the public config endpoint so one env-agnostic
 * image works across environments.
 */
export function useRuntimeOidcIssuer(): string | null {
  const [issuer, setIssuer] = useState<string | null>(
    () => process.env.NEXT_PUBLIC_OIDC_ISSUER?.trim() || null,
  );

  useEffect(() => {
    if (issuer) return;
    let cancelled = false;

    fetch("/api/config/public", { cache: "no-store" })
      .then(async (response) =>
        response.ok ? ((await response.json()) as PublicConfig) : null,
      )
      .then((body) => {
        if (cancelled) return;
        const runtimeIssuer =
          typeof body?.oidcIssuer === "string" ? body.oidcIssuer.trim() : "";
        if (runtimeIssuer) setIssuer(runtimeIssuer);
      })
      .catch(() => {});

    return () => {
      cancelled = true;
    };
  }, [issuer]);

  return issuer;
}
