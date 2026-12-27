import React from 'react';
import { screen } from '@testing-library/react';
import { renderWithIntl } from '@/__tests__/utils/test-utils';
import { vi } from 'vitest';
import PrivacyPage from '@/app/[locale]/legal/privacy/page';

vi.mock('@/components/DashboardLayout', () => ({
  default: ({ children }: { children: React.ReactNode }) => <div data-testid="dashboard-layout">{children}</div>,
}));


describe('PrivacyPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders the page title', () => {
    renderWithIntl(<PrivacyPage />);
    expect(screen.getByText('Kebijakan Privasi')).toBeInTheDocument();
  });

  it('renders version information', () => {
    renderWithIntl(<PrivacyPage />);
    expect(screen.getByText(/Versi 1.0/)).toBeInTheDocument();
    expect(screen.getByText(/Januari 2026/)).toBeInTheDocument();
  });

  it('renders all section headings', () => {
    renderWithIntl(<PrivacyPage />);
    
    expect(screen.getByRole('heading', { name: '1. Pengumpulan Informasi', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '2. Penggunaan Informasi', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '3. Keamanan Data', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '4. Berbagi Informasi', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '5. Hak Pengguna', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '6. Kepatuhan Regulasi', level: 2 })).toBeInTheDocument();
  });

  it('renders contact email in footer', () => {
    renderWithIntl(<PrivacyPage />);
    expect(screen.getByText(/privacy@payu.fajjjar.my.id/)).toBeInTheDocument();
  });

  it('uses DashboardLayout wrapper', () => {
    renderWithIntl(<PrivacyPage />);
    expect(screen.getByTestId('dashboard-layout')).toBeInTheDocument();
  });

  it('renders introductory text for each section', () => {
    renderWithIntl(<PrivacyPage />);
    
    expect(screen.getByText(/Kami mengumpulkan informasi yang Anda berikan secara langsung/)).toBeInTheDocument();
    expect(screen.getByText(/Informasi yang dikumpulkan digunakan untuk menyediakan/)).toBeInTheDocument();
    expect(screen.getByText(/Kami menerapkan standar keamanan industri/)).toBeInTheDocument();
  });

  it('renders SVG icons', () => {
    renderWithIntl(<PrivacyPage />);
    const svgs = document.querySelectorAll('svg');
    expect(svgs.length).toBeGreaterThan(0);
  });

  it('mentions data encryption', () => {
    renderWithIntl(<PrivacyPage />);
    expect(screen.getByText(/dienkripsi/)).toBeInTheDocument();
  });

  it('mentions SSL/TLS protocols', () => {
    renderWithIntl(<PrivacyPage />);
    expect(screen.getByText(/SSL\/TLS/)).toBeInTheDocument();
  });
});
