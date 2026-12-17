import { NextResponse } from "next/server";

export const dynamic = "force-dynamic";

export async function GET() {
  const oidcIssuer = process.env.OIDC_ISSUER?.trim() || null;
  return NextResponse.json(
    { oidcIssuer },
    { headers: { "Cache-Control": "no-store, no-cache, must-revalidate" } },
  );
}
