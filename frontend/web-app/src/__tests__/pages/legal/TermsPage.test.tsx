import React from 'react';
import { screen } from '@testing-library/react';
import { renderWithIntl } from '@/__tests__/utils/test-utils';
import { vi } from 'vitest';
import TermsPage from '@/app/[locale]/legal/terms/page';

vi.mock('@/components/DashboardLayout', () => ({
  default: ({ children }: { children: React.ReactNode }) => <div data-testid="dashboard-layout">{children}</div>,
}));


describe('TermsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders the page title', () => {
    renderWithIntl(<TermsPage />);
    expect(screen.getByText('Syarat dan Ketentuan')).toBeInTheDocument();
  });

  it('renders version information', () => {
    renderWithIntl(<TermsPage />);
    expect(screen.getByText(/Versi 1.0/)).toBeInTheDocument();
    expect(screen.getByText(/Januari 2026/)).toBeInTheDocument();
  });

  it('renders all section headings', () => {
    renderWithIntl(<TermsPage />);
    
    expect(screen.getByRole('heading', { name: '1. Penerimaan Ketentuan', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '2. Deskripsi Layanan', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '3. Tanggung Jawab Pengguna', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '4. Privasi dan Keamanan', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '5. Batasan Tanggung Jawab', level: 2 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '6. Perubahan Ketentuan', level: 2 })).toBeInTheDocument();
  });

  it('renders contact email in footer', () => {
    renderWithIntl(<TermsPage />);
    expect(screen.getByText(/support@payu.fajjjar.my.id/)).toBeInTheDocument();
  });

  it('uses DashboardLayout wrapper', () => {
    renderWithIntl(<TermsPage />);
    expect(screen.getByTestId('dashboard-layout')).toBeInTheDocument();
  });

  it('renders introductory text for each section', () => {
    renderWithIntl(<TermsPage />);
    
    expect(screen.getByText(/Dengan mengakses dan menggunakan layanan PayU/)).toBeInTheDocument();
    expect(screen.getByText(/PayU menyediakan platform perbankan digital/)).toBeInTheDocument();
    expect(screen.getByText(/Pengguna bertanggung jawab untuk menjaga kerahasiaan/)).toBeInTheDocument();
  });

  it('renders SVG icons', () => {
    renderWithIntl(<TermsPage />);
    const svgs = document.querySelectorAll('svg');
    expect(svgs.length).toBeGreaterThan(0);
  });
});
