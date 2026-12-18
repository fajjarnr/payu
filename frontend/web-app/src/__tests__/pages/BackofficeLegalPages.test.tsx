import React from "react";
import { screen } from "@testing-library/react";
import "@testing-library/jest-dom";
import BackofficeLegalPage from "@/app/[locale]/backoffice/legal/page";
import BackofficeLegalPrivacyPage from "@/app/[locale]/backoffice/legal/privacy/page";
import { renderWithIntl } from "@/__tests__/utils/test-utils";
vi.mock("@/lib/navigation", async (importOriginal) => {
  const actual = (await importOriginal()) as Record<string, unknown>;
  return {
    ...actual,
    Link: ({ children, href }: { children: React.ReactNode; href: string }) => (
      <a href={href}>{children}</a>
    ),
  };
});

describe("backoffice legal screens", () => {
  it("renders the document panels without inventing documents", () => {
    renderWithIntl(<BackofficeLegalPage />);

    expect(screen.getByText("Dokumen hukum")).toBeInTheDocument();
    expect(screen.getByText("Persetujuan")).toBeInTheDocument();
    expect(
      screen.getByText("Belum ada dokumen hukum yang tersedia melalui API"),
    ).toBeInTheDocument();
    expect(
      screen.queryByText("Syarat & Ketentuan Umum"),
    ).not.toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: /kebijakan privasi/i }).getAttribute("href"),
    ).toBe("/id/backoffice/legal/privacy");
  });

  it("renders the privacy composition with honest empty sections", () => {
    renderWithIntl(<BackofficeLegalPrivacyPage />);

    expect(screen.getByText("Kebijakan Privasi")).toBeInTheDocument();
    expect(screen.getByText("Data yang kami kumpulkan")).toBeInTheDocument();
    expect(screen.getByText("Hak Anda (UU PDP)")).toBeInTheDocument();
    expect(screen.getByText("Pemetaan data pribadi")).toBeInTheDocument();
    expect(screen.queryByText(/v3\.8/)).not.toBeInTheDocument();
    expect(screen.getByText("Belum ada versi kebijakan yang dipublikasikan")).toBeInTheDocument();
  });
});
