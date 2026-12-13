import React from "react";
import { render, screen } from "@testing-library/react";
import "@testing-library/jest-dom";
import BackofficeLayout from "@/app/[locale]/backoffice/_components/BackofficeShell";

let currentPath = "/backoffice/legal/privacy";

vi.mock("@/lib/navigation", async (importOriginal) => {
  const actual = (await importOriginal()) as Record<string, unknown>;
  return {
    ...actual,
    usePathname: () => currentPath,
    Link: ({ children, href }: { children: React.ReactNode; href: string }) => (
      <a href={href}>{children}</a>
    ),
  };
});

vi.mock("@/components/ThemeToggle", () => ({
  default: () => <button type="button">Tema</button>,
}));

vi.mock("@/components/MobileNav", () => ({
  default: () => <nav aria-label="Navigasi seluler" />,
}));

describe("backoffice sidebar active state", () => {
  it("highlights Legal Privacy, not its Legal parent, on the privacy route", () => {
    currentPath = "/backoffice/legal/privacy";
    render(
      <BackofficeLayout>
        <div>Konten</div>
      </BackofficeLayout>,
    );

    const privacyItem = screen.getByRole("link", { name: /legal privacy/i }).closest("li");
    const legalItem = screen.getByRole("link", { name: /^legal$/i }).closest("li");
    expect(privacyItem?.className).toContain("ant-menu-item-selected");
    expect(legalItem?.className).not.toContain("ant-menu-item-selected");
  });

  it("highlights Legal on the legal index route", () => {
    currentPath = "/backoffice/legal";
    render(
      <BackofficeLayout>
        <div>Konten</div>
      </BackofficeLayout>,
    );

    const legalItem = screen.getByRole("link", { name: /^legal$/i }).closest("li");
    expect(legalItem?.className).toContain("ant-menu-item-selected");
  });
});
