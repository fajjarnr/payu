import type * as Navigation from "@/lib/navigation";
import React from "react";
import { screen } from "@testing-library/react";
import { vi } from "vitest";
import { renderWithIntl } from "@/__tests__/utils/test-utils";

const { pathname } = vi.hoisted(() => ({
  pathname: { current: "/backoffice/campaigns" },
}));
vi.mock("@/lib/navigation", async (importOriginal) => ({
  ...(await importOriginal<typeof Navigation>()),
  usePathname: () => pathname.current,
}));

vi.mock("@/components/MobileNav", () => ({
  __esModule: true,
  default: () => <div data-testid="mobile-nav" />,
}));

import BackofficeLayout from "@/app/[locale]/backoffice/_components/BackofficeShell";

describe("BackofficeLayout admin shell", () => {
  it("renders the design brand, groups, navigation and footer", () => {
    renderWithIntl(
      <BackofficeLayout>
        <div>Admin content</div>
      </BackofficeLayout>,
    );

    expect(screen.getByText("PayU")).toBeInTheDocument();
    expect(screen.getByText("Operations")).toBeInTheDocument();
    expect(screen.getAllByText("OP").length).toBeGreaterThanOrEqual(2);
    for (const group of ["Operasional", "Konten & Pertumbuhan", "Kepatuhan"]) {
      expect(screen.getByText(group)).toBeInTheDocument();
    }
    for (const label of [
      "Command Center",
      "KYC Reviews",
      "Fraud Monitoring",
      "Customer Service",
      "CMS Content",
      "Campaigns",
      "Partners",
      "Compliance Audit",
      "FX Rates",
      "Legal",
      "Legal Privacy",
    ]) {
      expect(screen.getByRole("link", { name: label })).toBeInTheDocument();
    }
    expect(
      screen.getByRole("link", { name: "Lihat situs utama" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Operator 12")).toBeInTheDocument();
    expect(screen.getByText("Super admin")).toBeInTheDocument();
    expect(screen.getByText("Admin content")).toBeInTheDocument();
  });

  it("uses the design topbar and selects the current admin page", () => {
    renderWithIntl(
      <BackofficeLayout>
        <div>Admin content</div>
      </BackofficeLayout>,
    );

    expect(screen.getByLabelText("Buka menu")).toBeInTheDocument();
    expect(screen.getAllByText("Campaigns").length).toBeGreaterThanOrEqual(1);
    expect(
      screen.getByText("PayU Operations · Production"),
    ).toBeInTheDocument();
    expect(
      screen.getByPlaceholderText("Cari halaman admin..."),
    ).toBeInTheDocument();
    expect(screen.getByText("⌘K")).toBeInTheDocument();
    expect(screen.getByLabelText("Notifikasi")).toBeInTheDocument();
    expect(screen.getByTestId("mobile-nav")).toBeInTheDocument();

    const activeLink = screen.getByRole("link", { name: "Campaigns" });
    expect(activeLink.closest(".ant-menu-item")).toHaveClass(
      "ant-menu-item-selected",
    );
  });
});
