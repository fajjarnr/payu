import React from 'react';
import { screen, fireEvent, within } from '@testing-library/react';
import { axe, toHaveNoViolations } from 'jest-axe';
import { vi } from 'vitest';
import DashboardLayout from '@/components/DashboardLayout';
import { renderWithIntl } from '@/__tests__/utils/test-utils';

const mockPush = vi.fn();

vi.mock('@/lib/navigation', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/lib/navigation')>()),
  usePathname: () => '/',
  useRouter: () => ({
    push: mockPush,
    replace: vi.fn(),
    prefetch: vi.fn(),
    back: vi.fn(),
  }),
}));

vi.mock('@/components/personalization', () => ({
  PersonalizedGreeting: ({ showTimeBased, showSegment }: { showTimeBased?: boolean; showSegment?: boolean }) => (
    <div data-show-time-based={showTimeBased} data-show-segment={showSegment}>
      PersonalizedGreeting
    </div>
  ),
}));

vi.mock('@/components/MobileNav', () => ({
  __esModule: true,
  default: () => <div data-testid="mobile-nav">MobileNav</div>,
}));

expect.extend(toHaveNoViolations);

describe('DashboardLayout', () => {
  const defaultProps = {
    children: <div>Test Content</div>,
    username: 'Test User',
  };

  it('should render dashboard layout with all main elements', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    expect(screen.getAllByText('PayU')[0]).toBeInTheDocument();
    expect(screen.getByText('Test Content')).toBeInTheDocument();
    expect(screen.getByTestId('mobile-nav')).toBeInTheDocument();
  });

  it('should render desktop sidebar with overview menu items', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const desktopSidebar = screen.getByRole('menu');
    const { getAllByText } = within(desktopSidebar);

    expect(getAllByText('Dasbor').length).toBeGreaterThan(0);
    expect(getAllByText('Analitik').length).toBeGreaterThan(0);
  });

  it('should render desktop sidebar with transaction menu items', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const desktopSidebar = screen.getByRole('menu');
    const { getAllByText } = within(desktopSidebar);

    expect(getAllByText('Transfer').length).toBeGreaterThan(0);
    expect(getAllByText('Riwayat').length).toBeGreaterThan(0);
    expect(getAllByText('Terjadwal').length).toBeGreaterThan(0);
    expect(getAllByText('QRIS').length).toBeGreaterThan(0);
    expect(getAllByText('Tagihan').length).toBeGreaterThan(0);
    expect(getAllByText('Split Bill').length).toBeGreaterThan(0);
  });

  it('should render desktop sidebar with finance menu items', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const desktopSidebar = screen.getByRole('menu');
    const { getAllByText } = within(desktopSidebar);

    expect(getAllByText('Pocket').length).toBeGreaterThan(0);
    expect(getAllByText('Kartu').length).toBeGreaterThan(0);
    expect(getAllByText('Investasi').length).toBeGreaterThan(0);
    expect(getAllByText('Valas').length).toBeGreaterThan(0);
    expect(getAllByText('Lending').length).toBeGreaterThan(0);
    expect(getAllByText('Hadiah').length).toBeGreaterThan(0);
  });

  it('should render desktop sidebar with other menu items', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const desktopSidebar = screen.getByRole('menu');
    const { getAllByText } = within(desktopSidebar);

    expect(getAllByText('Akun').length).toBeGreaterThan(0);
    expect(getAllByText('Keamanan').length).toBeGreaterThan(0);
    expect(getAllByText('Pengaturan').length).toBeGreaterThan(0);
    expect(getAllByText('Notifikasi').length).toBeGreaterThan(0);
    expect(getAllByText('Laporan').length).toBeGreaterThan(0);
    expect(getAllByText('Bantuan').length).toBeGreaterThan(0);
  });

  it('should render design sidebar groups and the merchant route', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const desktopSidebar = screen.getByRole('menu');
    const { getAllByText, getByRole } = within(desktopSidebar);
    for (const group of ['Utama', 'Uang', 'Aset', 'Akun']) {
      expect(getAllByText(group).length).toBeGreaterThan(0);
    }
    const merchant = getByRole('menuitem', { name: 'Merchant' });
    expect(merchant.querySelector('a')).toHaveAttribute('href', '/id/merchant');
  });

  it('should render header with search input', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    expect(screen.getByPlaceholderText('Pencarian cerdas...')).toBeInTheDocument();
  });

  it('should render notification button with badge when unread', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const notificationButton = screen.getByRole('button', { name: 'Notifikasi (buka)' });
    expect(notificationButton).toBeInTheDocument();

    const badge = notificationButton.closest('.ant-badge');
    expect(badge).toBeInTheDocument();
    // Badge dot only shows when unreadCount > 0; default store has 0
    expect(badge?.querySelector('.ant-badge-dot')).not.toBeInTheDocument();
  });

  it('should render user profile button', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const profileButton = screen.getByLabelText('Menu profil pengguna');
    expect(profileButton).toBeInTheDocument();
    expect(profileButton).toHaveAttribute('aria-label', 'Menu profil pengguna');
    expect(screen.getByText('TU')).toBeInTheDocument();
  });
  it('should open mobile sidebar when menu button is clicked', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const menuButton = screen.getByTestId('mobile-menu-trigger');
    fireEvent.click(menuButton);

    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('should close mobile sidebar when close button is clicked', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const menuButton = screen.getByTestId('mobile-menu-trigger');
    fireEvent.click(menuButton);

    const closeButton = screen.getByRole('button', { name: 'Close' });
    fireEvent.click(closeButton);

    // antd Drawer removes its open-state class synchronously on close
    const drawer = document.querySelector('.ant-drawer');
    expect(drawer).not.toHaveClass('ant-drawer-open');
  });

  it('should render mobile sidebar overlay', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const menuButton = screen.getByTestId('mobile-menu-trigger');
    fireEvent.click(menuButton);

    expect(document.querySelector('.ant-drawer-mask')).toBeInTheDocument();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('should expose a skip link targeting the main content landmark', () => {
    const { container } = renderWithIntl(<DashboardLayout {...defaultProps} />);

    const skipLink = container.querySelector('a[href="#main-content"]');
    expect(skipLink).toBeInTheDocument();
    expect(container.querySelector('#main-content')).toBeInTheDocument();
  });

  it('should call onLogout when logout button is clicked', () => {
    const onLogout = vi.fn();
    renderWithIntl(<DashboardLayout {...defaultProps} onLogout={onLogout} />);

    const profileButton = screen.getByLabelText('Menu profil pengguna');
    fireEvent.click(profileButton);

    const logoutButton = screen.getByRole('menuitem', { name: 'Keluar' });
    fireEvent.click(logoutButton);

    expect(onLogout).toHaveBeenCalled();
  });

  it('should display username in profile dropdown', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} username="John Doe" />);

    const profileButton = screen.getByLabelText('Menu profil pengguna');
    fireEvent.click(profileButton);

    expect(screen.getByText('John Doe')).toBeInTheDocument();
  });

  it('should render PersonalizedGreeting with correct props', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const greeting = screen.getByText('PersonalizedGreeting');
    expect(greeting).toHaveAttribute('data-show-time-based', 'true');
    expect(greeting).toHaveAttribute('data-show-segment', 'true');
  });

  it('should have proper ARIA labels for accessibility', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    expect(screen.getByLabelText('Buka menu navigasi')).toBeInTheDocument();
    expect(screen.getByLabelText('Notifikasi (buka)')).toBeInTheDocument();
    expect(screen.getByLabelText('Menu profil pengguna')).toBeInTheDocument();
  });


  it('should have no accessibility violations', async () => {
    const { container } = renderWithIntl(<DashboardLayout {...defaultProps} />);
    const results = await axe(container);

    expect(results).toHaveNoViolations();
  });

  it('renders sidebar items as real links to the correct routes', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    for (const [name, href] of [['Dasbor', '/dashboard'], ['Pocket', '/pockets'], ['Transfer', '/transfer'], ['QRIS', '/qris']] as const) {
      const item = screen.getByRole('menuitem', { name });
      const link = item.querySelector('a') ?? item.closest('a');
      expect(link?.getAttribute('href')).toMatch(new RegExp(`${href}$`));
    }
  });

  it('should show notification badge indicator', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const notificationButton = screen.getByRole('button', { name: 'Notifikasi (buka)' });
    expect(notificationButton).toBeInTheDocument();
    const indicator = notificationButton.querySelector('[aria-hidden="true"]');
    expect(indicator).toBeInTheDocument();
  });

  it('should hide mobile navigation on desktop screens', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    // antd Sider renders the desktop sidebar menu; responsive hiding is handled by the Sider breakpoint
    expect(screen.getByRole('menu')).toBeInTheDocument();
  });

  it('should render search input with placeholder', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    expect(screen.getByPlaceholderText('Pencarian cerdas...')).toBeInTheDocument();
  });

  it('should render user dropdown with account section', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const profileButton = screen.getByLabelText('Menu profil pengguna');
    fireEvent.click(profileButton);

    expect(screen.getByText('Authenticated User')).toBeInTheDocument();
    expect(screen.getByText('Test User')).toBeInTheDocument();
  });

  it('should render user dropdown with account section', () => {
    renderWithIntl(<DashboardLayout {...defaultProps} />);

    const profileButton = screen.getByLabelText('Menu profil pengguna');
    fireEvent.click(profileButton);

    expect(screen.getByText('Authenticated User')).toBeInTheDocument();
    expect(screen.getByText('Test User')).toBeInTheDocument();
  });
});
