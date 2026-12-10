import { describe, it, expect, vi, beforeEach } from 'vitest';
import { renderWithIntl as render, screen } from '@/__tests__/utils/test-utils';
import CardsPage from '@/app/[locale]/cards/page';

vi.mock('@/components/DashboardLayout', () => ({
  default: ({ children }: { children: React.ReactNode }) => (
    <div data-testid="dashboard-layout">{children}</div>
  ),
}));


vi.mock('@/hooks/useCards', () => ({
  useCards: () => ({
    data: [
      {
        id: 'card_1',
        cardNumber: '****-****-****-1234',
        cardType: 'VIRTUAL',
        status: 'ACTIVE',
        dailyLimit: 10000000,
        expiryDate: '12/28',
      },
    ],
    isLoading: false,
  }),
  useFreezeCard: () => ({ mutateAsync: vi.fn() }),
  useUnfreezeCard: () => ({ mutateAsync: vi.fn() }),
  useCreateCard: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeleteCard: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdateCard: () => ({ mutateAsync: vi.fn(), isPending: false }),
}));

describe('CardsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('should render within DashboardLayout', () => {
    render(<CardsPage />);
    expect(screen.getByTestId('dashboard-layout')).toBeInTheDocument();
  });

  it('should render page title', () => {
    render(<CardsPage />);
    expect(screen.getByText('Kartu')).toBeInTheDocument();
  });

  it('should render new card button', () => {
    render(<CardsPage />);
    expect(screen.getByText('Kartu baru')).toBeInTheDocument();
  });

  it('should render card controls section', () => {
    render(<CardsPage />);
    expect(screen.getByText('Kontrol kartu')).toBeInTheDocument();
  });

  it('should render card transaction toggles', () => {
    render(<CardsPage />);
    expect(screen.getByText('Transaksi online')).toBeInTheDocument();
    expect(screen.getByText('Transaksi luar negeri')).toBeInTheDocument();
  });
});
