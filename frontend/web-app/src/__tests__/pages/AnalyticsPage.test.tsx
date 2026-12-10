import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import { NextIntlClientProvider } from "next-intl";
import idMessages from "../../../messages/id.json";
import AnalyticsPage from "@/app/[locale]/analytics/page";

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
  useAuthStore: (selector: (s: unknown) => unknown) =>
    selector({
      user: { id: "user_1" },
      accountId: "acct_1",
      isAuthenticated: true,
    }),
}));
const { wsMock, cashFlowMock, trendsMock } = vi.hoisted(() => ({
  wsMock: vi.fn(
    (..._args: unknown[]): { isConnected: boolean; data: unknown } => ({
      isConnected: true,
      data: {
        totalIncome: 25000000,
        totalExpense: 15000000,
        monthlySavings: 10000000,
        investmentROI: 8.5,
        spendingByCategory: [],
        monthlyTrend: [],
      },
    }),
  ),
  cashFlowMock: vi.fn(
    (..._args: unknown[]): { data: unknown; isLoading: boolean } => ({
      data: undefined,
      isLoading: false,
    }),
  ),
  trendsMock: vi.fn(
    (..._args: unknown[]): { data: unknown; isLoading: boolean } => ({
      data: undefined,
      isLoading: false,
    }),
  ),
}));

vi.mock("@/hooks/useAnalytics", () => ({
  useAnalyticsWebSocket: (...args: [unknown]) => wsMock(...args),
  useCashFlow: (...args: [unknown]) => cashFlowMock(...args),
  useSpendingTrends: (...args: [unknown]) => trendsMock(...args),
  useUserMetrics: () => ({ data: { totalTransactions: 148 } }),
}));
// Mock plots to avoid canvas rendering issues in jsdom
vi.mock("@ant-design/plots", () => ({
  Column: ({ data }: { data: unknown[] }) => (
    <div data-testid="trajectory-column">{data.length}</div>
  ),
  Pie: ({ data }: { data: unknown[] }) => (
    <div data-testid="breakdown-pie">{data.length}</div>
  ),
}));

const renderWithProviders = (ui: React.ReactElement) =>
  render(
    <NextIntlClientProvider locale="id" messages={idMessages}>
      {ui}
    </NextIntlClientProvider>,
  );

describe("AnalyticsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("should render within DashboardLayout", () => {
    renderWithProviders(<AnalyticsPage />);
    expect(screen.getByTestId("dashboard-layout")).toBeInTheDocument();
  });

  it("should render page title", () => {
    renderWithProviders(<AnalyticsPage />);
    expect(screen.getByText("Analitik")).toBeInTheDocument();
  });

  it("should render financial summary cards", () => {
    renderWithProviders(<AnalyticsPage />);
    expect(screen.getByText("Pemasukan")).toBeInTheDocument();
    expect(screen.getByText("Pengeluaran")).toBeInTheDocument();
    expect(screen.getByText("Rasio tabungan")).toBeInTheDocument();
    expect(screen.getAllByText("Transaksi").length).toBeGreaterThan(0);
  });

  it("should render chart sections", () => {
    renderWithProviders(<AnalyticsPage />);
    expect(screen.getByText("Tren pengeluaran")).toBeInTheDocument();
    expect(screen.getByText("Kategori")).toBeInTheDocument();
  });

  it("should show live connection status", () => {
    renderWithProviders(<AnalyticsPage />);
    expect(screen.getByText("Live Update")).toBeInTheDocument();
  });

  it("hydrates from REST when the websocket has no data", () => {
    wsMock.mockReturnValueOnce({ isConnected: false, data: null });
    cashFlowMock.mockReturnValueOnce({
      data: { income: "5000000", expenses: "3000000", netCashFlow: "2000000" },
      isLoading: false,
    });
    trendsMock.mockReturnValueOnce({
      data: {
        totalSpending: "3000000",
        monthOverMonthChange: -5,
        categories: [
          { category: "Makanan", amount: "1500000", percentage: 50 },
        ],
      },
      isLoading: false,
    });
    renderWithProviders(<AnalyticsPage />);
    expect(screen.getByText("Rp 5.000.000")).toBeInTheDocument();
    expect(screen.getAllByText("Makanan").length).toBeGreaterThan(0);
  });

  it("queries analytics by accountId, the event key (FE-AUDIT-006)", () => {
    renderWithProviders(<AnalyticsPage />);
    // Transaction/wallet events are keyed by account_id (backend BUG-AUTH-013);
    // querying by Keycloak sub returns zero rows.
    expect(cashFlowMock).toHaveBeenCalledWith("acct_1");
    expect(trendsMock).toHaveBeenCalledWith("acct_1");
    expect(wsMock).toHaveBeenCalledWith("acct_1");
  });
});
