import { describe, it, expect, vi, beforeEach } from 'vitest';
import { screen } from '@testing-library/react';
import SettingsPage from '@/app/[locale]/settings/page';
import { renderWithIntl } from '@/__tests__/utils/test-utils';

vi.mock('@/components/DashboardLayout', () => ({
  default: ({ children }: { children: React.ReactNode }) => (
    <div data-testid="dashboard-layout">{children}</div>
  ),
}));


vi.mock('@/components/settings/statement-downloader', () => ({
  default: () => <div data-testid="statement-downloader">Statement Downloader</div>,
}));

describe('SettingsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('should render within DashboardLayout', () => {
    renderWithIntl(<SettingsPage />);
    expect(screen.getByTestId('dashboard-layout')).toBeInTheDocument();
  });

  it('should render page title', () => {
    renderWithIntl(<SettingsPage />);
    expect(screen.getByText('Pengaturan')).toBeInTheDocument();
  });

  it('should render profile section', () => {
    renderWithIntl(<SettingsPage />);
    expect(screen.getByText('Pengguna PayU')).toBeInTheDocument();
    expect(screen.getByText('Premium Member')).toBeInTheDocument();
  });

  it('should render profile form fields', () => {
    renderWithIntl(<SettingsPage />);
    expect(screen.getByText('Nama Lengkap (Sesuai KTP)')).toBeInTheDocument();
    expect(screen.getByText('NIK')).toBeInTheDocument();
  });

  it('should render e-statement section', () => {
    renderWithIntl(<SettingsPage />);
    expect(screen.getByText('E-Statement')).toBeInTheDocument();
  });

  it('should render session actions', () => {
    renderWithIntl(<SettingsPage />);
    expect(screen.getByText('Simpan profil')).toBeInTheDocument();
    expect(screen.getByText('Hapus Sesi')).toBeInTheDocument();
  });
});
