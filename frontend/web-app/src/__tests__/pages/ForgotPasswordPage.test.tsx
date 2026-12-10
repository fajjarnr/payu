import { describe, it, vi, beforeEach } from "vitest";
import { screen, fireEvent } from "@testing-library/react";
import ForgotPasswordPage from "@/app/[locale]/forgot-password/page";
import { renderWithIntl } from "@/__tests__/utils/test-utils";

vi.mock("@/lib/notify", () => ({
  notify: { error: vi.fn(), info: vi.fn(), success: vi.fn(), warning: vi.fn() },
}));

vi.mock("@/lib/navigation", () => ({
  Link: ({
    children,
    ...props
  }: React.AnchorHTMLAttributes<HTMLAnchorElement> & {
    children: React.ReactNode;
  }) => <a {...props}>{children}</a>,
}));

describe("ForgotPasswordPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("should render the form heading and email input", () => {
    renderWithIntl(<ForgotPasswordPage />);
    expect(
      screen.getByRole("heading", { level: 2, name: "Lupa kata sandi" }),
    ).toBeInTheDocument();
    expect(screen.getByLabelText("Email terdaftar")).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Kirim kode" }),
    ).toBeInTheDocument();
  });

  it("should warn when submitting without an email", async () => {
    renderWithIntl(<ForgotPasswordPage />);
    fireEvent.click(screen.getByRole("button", { name: "Kirim kode" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Email wajib diisi");
  });

  it("hands the browser to the identity provider reset flow", async () => {
    // The BFF has no forgot-password route; the real flow is Keycloak's own
    // reset-credentials screen, so assert the redirect rather than a fetch.
    process.env.NEXT_PUBLIC_OIDC_ISSUER = "https://sso-test.example.com/realms/payu";
    const assign = vi.fn();
    vi.stubGlobal("location", {
      ...window.location,
      assign,
      origin: "https://payu-dev.apps.payu.ocp.fajjjar.my.id",
    });
    renderWithIntl(<ForgotPasswordPage />);
    fireEvent.change(screen.getByLabelText("Email terdaftar"), {
      target: { value: "user@payu.id" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Kirim kode" }));
    await vi.waitFor(() => {
      expect(assign).toHaveBeenCalledWith(
        expect.stringContaining("/login-actions/reset-credentials"),
      );
    });
    vi.unstubAllGlobals();
    delete process.env.NEXT_PUBLIC_OIDC_ISSUER;
  });
});
