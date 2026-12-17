import { describe, it, expect, vi, beforeEach } from "vitest";
import { screen } from "@testing-library/react";
import { renderWithIntl } from "@/__tests__/utils/test-utils";
import SecurityPage from "@/app/[locale]/security/page";


vi.mock("@/lib/navigation", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/navigation")>()),
  Link: ({ children, href }: { children: React.ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));

vi.mock("@/components/DashboardLayout", () => ({
  default: ({ children }: { children: React.ReactNode }) => (
    <div data-testid="dashboard-layout">{children}</div>
  ),
}));

vi.mock("@/stores/authStore", () => ({
  useAuthStore: () => ({
    user: { id: "user_1" },
    isAuthenticated: true,
  }),
}));

vi.mock("@/hooks/useBiometrics", () => ({
  useBiometricRegistrations: () => ({
    data: [],
    isLoading: false,
  }),
  useRegisterBiometric: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRevokeBiometric: () => ({ mutateAsync: vi.fn() }),
}));

describe("SecurityPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("should render within DashboardLayout", () => {
    renderWithIntl(<SecurityPage />);
    expect(screen.getByTestId("dashboard-layout")).toBeInTheDocument();
  });

  it("should render page title", () => {
    renderWithIntl(<SecurityPage />);
    expect(screen.getByText("Keamanan")).toBeInTheDocument();
  });

  it("should render biometric MFA section", () => {
    renderWithIntl(<SecurityPage />);
    expect(screen.getAllByText("MFA Biometrik").length).toBeGreaterThan(0);
  });

  it("should render device tokens section", () => {
    renderWithIntl(<SecurityPage />);
    expect(screen.getByText("Token Perangkat")).toBeInTheDocument();
  });

  it("should render active devices panel", () => {
    renderWithIntl(<SecurityPage />);
    expect(screen.getByText("Perangkat aktif")).toBeInTheDocument();
  });

  it("should render panic protocol", () => {
    renderWithIntl(<SecurityPage />);
    expect(screen.getByText("Protokol Panic.")).toBeInTheDocument();
  });

  it("should render the SSO action from runtime public config", async () => {
    const previous = process.env.NEXT_PUBLIC_OIDC_ISSUER;
    delete process.env.NEXT_PUBLIC_OIDC_ISSUER;
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({ oidcIssuer: "https://sso-dev.example.test/realms/payu" }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      ),
    );
    try {
      renderWithIntl(<SecurityPage />);
      const link = await screen.findByRole("link", { name: /Atur Autentikator/ });
      expect(link).toHaveAttribute(
        "href",
        "https://sso-dev.example.test/realms/payu/account/#/security/signingin",
      );
    } finally {
      fetchMock.mockRestore();
      if (previous === undefined) delete process.env.NEXT_PUBLIC_OIDC_ISSUER;
      else process.env.NEXT_PUBLIC_OIDC_ISSUER = previous;
    }
  });
});
