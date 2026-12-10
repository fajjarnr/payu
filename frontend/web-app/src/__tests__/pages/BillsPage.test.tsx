import { describe, it, expect, vi, beforeEach } from 'vitest';
import type * as TanstackReactQuery from '@tanstack/react-query';
import { renderWithIntl as render, screen } from '@/__tests__/utils/test-utils';
import BillsPage from '@/app/[locale]/bills/page';

vi.mock('@/components/DashboardLayout', () => ({
  default: ({ children }: { children: React.ReactNode }) => (
    <div data-testid="dashboard-layout">{children}</div>
  ),
}));


vi.mock('@/stores/uiStore', () => ({
  useUIStore: () => ({
    showToast: vi.fn(),
  }),
}));

vi.mock('@tanstack/react-query', async (importOriginal) => {
  const actual = await importOriginal<typeof TanstackReactQuery>();
  return {
    ...actual,
    useQuery: () => ({
      data: { content: [] },
      isLoading: false,
      error: null,
    }),
    useMutation: () => ({
      mutateAsync: vi.fn(),
      isPending: false,
    }),
  };
});

vi.mock('@/lib/api', () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
  },
}));

describe('BillsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('should render within DashboardLayout', () => {
    render(<BillsPage />);
    expect(screen.getByTestId('dashboard-layout')).toBeInTheDocument();
  });

  it('should render page title', () => {
    render(<BillsPage />);
    expect(screen.getByText('Tagihan')).toBeInTheDocument();
  });

  it('should render biller categories', () => {
    render(<BillsPage />);
    expect(screen.getByText('Kategori')).toBeInTheDocument();
  });

  it('should render biller options', () => {
    render(<BillsPage />);
    expect(screen.getByText('Pulsa')).toBeInTheDocument();
    expect(screen.getByText('Listrik (PLN)')).toBeInTheDocument();
    expect(screen.getByText('Air (PDAM)')).toBeInTheDocument();
  });

  it('should render recent activity section', () => {
    render(<BillsPage />);
    expect(screen.getByText('Riwayat pembayaran')).toBeInTheDocument();
  });

  it('shows billing summary stats above the payment panels', () => {
    render(<BillsPage />);
    expect(screen.getByText('Total tagihan')).toBeInTheDocument();
    expect(screen.getByText('Jumlah pembayaran')).toBeInTheDocument();
    expect(screen.getByText('Rata-rata tagihan')).toBeInTheDocument();
  });
});
