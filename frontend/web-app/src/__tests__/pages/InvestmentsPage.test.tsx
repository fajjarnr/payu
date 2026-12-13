import { describe, it, expect, vi, beforeEach } from 'vitest';
import { screen } from '@testing-library/react';
import InvestmentsPage from '@/app/[locale]/investments/page';
import { renderWithIntl } from '@/__tests__/utils/test-utils';

vi.mock('@/components/DashboardLayout', () => ({
  default: ({ children }: { children: React.ReactNode }) => (
    <div data-testid="dashboard-layout">{children}</div>
  ),
}));


vi.mock('@/stores/authStore', () => ({
  useAuthStore: () => ({
    user: { id: 'user_1' },
    isAuthenticated: true,
  }),
}));

const accountState = vi.hoisted(() => ({ isLoading: false, isError: false, hasData: true }));

vi.mock('@/hooks', () => ({
  useInvestmentAccount: () => ({
    // Shape mirrors the real backend /me payload (totalBalance numeric) —
    // the former `balance: Money` fantasy shape hid a live mapping bug
    // where the page always rendered Rp 0.
    data: accountState.hasData
      ? {
          id: 'acc_1',
          userId: 'user_1',
          totalBalance: 50000000,
          availableBalance: 50000000,
          lockedBalance: 0,
          status: 'ACTIVE',
        }
      : undefined,
    isLoading: accountState.isLoading,
    isError: accountState.isError,
  }),
  useBuyDeposit: () => ({
    mutateAsync: vi.fn(),
  }),
  useSellInvestment: () => ({
    mutateAsync: vi.fn(),
  }),
  useCreateInvestmentAccount: () => ({
    mutateAsync: vi.fn(),
  }),
}));

describe('InvestmentsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    accountState.isLoading = false;
    accountState.isError = false;
    accountState.hasData = true;
  });

  it('disables buy actions while the investment account is loading', () => {
    // Race found by E2E 2026-12-13: an early click saw account===undefined
    // and fired account creation for an existing user (400 already-exists).
    accountState.isLoading = true;
    accountState.hasData = false;
    renderWithIntl(<InvestmentsPage />);
    expect(screen.getByRole('button', { name: 'Investasi baru' })).toBeDisabled();
    expect(screen.getByTestId('invest-buy-button')).toBeDisabled();
  });

  it('enables buy actions after load settles without an account (first-time create flow)', () => {
    accountState.hasData = false;
    accountState.isError = true;
    renderWithIntl(<InvestmentsPage />);
    expect(screen.getByRole('button', { name: 'Investasi baru' })).not.toBeDisabled();
    expect(screen.getByTestId('invest-buy-button')).not.toBeDisabled();
  });

  it('should render within DashboardLayout', () => {
    renderWithIntl(<InvestmentsPage />);
    expect(screen.getByTestId('dashboard-layout')).toBeInTheDocument();
  });

  it('should render page title', () => {
    renderWithIntl(<InvestmentsPage />);
    expect(screen.getByText('Investasi')).toBeInTheDocument();
  });

  it('should offer the real new-investment action and no fake optimizer', () => {
    renderWithIntl(<InvestmentsPage />);
    expect(screen.getByRole('button', { name: 'Investasi baru' })).toBeInTheDocument();
    expect(screen.queryByTestId('optimize-portfolio-button')).not.toBeInTheDocument();
  });

  it('should render portfolio overview', () => {
    renderWithIntl(<InvestmentsPage />);
    expect(screen.getByText('Nilai portofolio')).toBeInTheDocument();
    expect(screen.getByTestId('portfolio-overview-card')).toHaveTextContent('50.000.000');
    expect(screen.queryByText('+Rp 12,4 Jt (8.2%)')).not.toBeInTheDocument();
    expect(screen.queryByText('Terjamin LPS')).not.toBeInTheDocument();
  });

  it('should show empty states when authoritative investment data is unavailable', () => {
    renderWithIntl(<InvestmentsPage />);
    expect(screen.getByTestId('investment-performance-empty')).toBeInTheDocument();
    expect(screen.getByTestId('investment-allocation-empty')).toBeInTheDocument();
    expect(screen.getByTestId('investment-products-empty')).toBeInTheDocument();
    expect(screen.getByTestId('investment-advice-empty')).toBeInTheDocument();
    expect(screen.queryByTestId('investment-product-0')).not.toBeInTheDocument();
    expect(screen.queryByText('Moderat-Agresif')).not.toBeInTheDocument();
  });
});
