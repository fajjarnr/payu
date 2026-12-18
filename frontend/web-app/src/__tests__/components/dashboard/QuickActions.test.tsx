import React from 'react';
import { renderWithIntl } from '@/__tests__/utils/test-utils';
import { screen, fireEvent, waitFor } from '@testing-library/react';
import { axe, toHaveNoViolations } from 'jest-axe';
import { vi } from 'vitest';
import { ArrowRightLeft, QrCode } from '@/components/icons';
import QuickActions from '@/components/dashboard/QuickActions';

expect.extend(toHaveNoViolations);

describe('QuickActions', () => {
  const mockActions = [
    {
      id: 'transfer',
      label: 'Transfer',
      icon: ArrowRightLeft,
      href: '/transfer',
      description: 'Kirim uang instan',
      ariaLabel: 'Transfer uang ke akun lain',
    },
    {
      id: 'qris',
      label: 'QRIS',
      icon: QrCode,
      href: '/qris',
      description: 'Scan QR untuk bayar',
      ariaLabel: 'Pembayaran QRIS',
    },
  ];

  it('should render quick actions correctly', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    expect(screen.getByText('Aksi cepat')).toBeInTheDocument();
    expect(screen.getByText('Transfer')).toBeInTheDocument();
    expect(screen.getByText('QRIS')).toBeInTheDocument();
  });

  it('should respect max actions limit', () => {
    const manyActions = Array(10).fill(null).map((_, i) => ({
      ...mockActions[0],
      id: `action-${i}`,
      label: `Action ${i}`,
      icon: ArrowRightLeft,
    }));

    renderWithIntl(<QuickActions actions={manyActions} maxActions={4} />);

    const actionLinks = screen.getAllByRole('link').filter((link) =>
      link.getAttribute('href')?.startsWith('/') &&
      link.getAttribute('data-testid') !== 'quick-actions-view-all'
    );
    expect(actionLinks.length).toBeLessThanOrEqual(4);
  });

  it('should enter edit mode when Edit button is clicked', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    const editButton = screen.getByLabelText('Edit urutan aksi cepat');
    fireEvent.click(editButton);

    expect(screen.getByText('Selesai')).toBeInTheDocument();
    // Use getAllByText since the drag hint appears in the status message
    expect(screen.getAllByText(/Gunakan tombol naik atau turun untuk mengatur ulang/).length).toBeGreaterThan(0);
  });

  it('should show drag hint in edit mode', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    const editButton = screen.getByLabelText('Edit urutan aksi cepat');
    fireEvent.click(editButton);

    expect(screen.getByText(/tombol panah atau tombol naik\/turun/)).toBeInTheDocument();
  });

  it('should exit edit mode when Selesai button is clicked', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    const editButton = screen.getByLabelText('Edit urutan aksi cepat');
    fireEvent.click(editButton);

    const doneButton = screen.getByLabelText('Selesai mengedit');
    fireEvent.click(doneButton);

    expect(screen.getByLabelText('Edit urutan aksi cepat')).toBeInTheDocument();
  });

  it('should call onReorder when actions are reordered', async () => {
    const onReorder = vi.fn();
    renderWithIntl(<QuickActions actions={mockActions} onReorder={onReorder} />);

    fireEvent.click(screen.getByLabelText('Edit urutan aksi cepat'));
    fireEvent.click(screen.getByLabelText('Pindahkan Transfer ke bawah'));

    expect(onReorder).toHaveBeenCalledTimes(1);
    expect(onReorder.mock.calls[0][0].map((a: { id: string }) => a.id)).toEqual(['qris', 'transfer']);
  });

  it('persists and restores reordered quick actions', async () => {
    const store = new Map<string, string>();
    Object.defineProperty(window, 'localStorage', {
      configurable: true,
      value: {
        getItem: (key: string) => store.get(key) ?? null,
        setItem: (key: string, value: string) => {
          store.set(key, String(value));
        },
        removeItem: (key: string) => {
          store.delete(key);
        },
        clear: () => store.clear(),
        key: (index: number) => Array.from(store.keys())[index] ?? null,
        get length() {
          return store.size;
        },
      },
    });
    const { unmount } = renderWithIntl(<QuickActions actions={mockActions} />);

    fireEvent.click(screen.getByLabelText('Edit urutan aksi cepat'));
    fireEvent.click(screen.getByLabelText('Pindahkan Transfer ke bawah'));

    expect(JSON.parse(localStorage.getItem('payu.quick-actions.order.v1') ?? 'null')).toEqual([
      'qris',
      'transfer',
    ]);
    unmount();

    renderWithIntl(<QuickActions actions={mockActions} />);
    await waitFor(() => {
      expect(screen.getAllByTestId(/^quick-action-/)[0]).toHaveAttribute('href', '/qris');
    });
    localStorage.clear();
  });

  it('should have no accessibility violations', async () => {
    const { container } = renderWithIntl(<QuickActions actions={mockActions} />);
    const results = await axe(container);

    expect(results).toHaveNoViolations();
  });

  it('should have proper ARIA attributes', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    const region = screen.getByRole('region');
    expect(region).toHaveAttribute('aria-labelledby', 'quick-actions-title');

    const title = screen.getByText('Aksi cepat');
    expect(title).toHaveAttribute('id', 'quick-actions-title');
  });

  it('should have accessible action links', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    const transferLink = screen.getByLabelText('Transfer uang ke akun lain');
    const qrisLink = screen.getByLabelText('Pembayaran QRIS');

    expect(transferLink).toBeInTheDocument();
    expect(transferLink).toHaveAttribute('href', '/transfer');

    expect(qrisLink).toBeInTheDocument();
    expect(qrisLink).toHaveAttribute('href', '/qris');
  });

  it('should update aria-pressed when toggling edit mode', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    const editButton = screen.getByLabelText('Edit urutan aksi cepat');
    expect(editButton).toHaveAttribute('aria-pressed', 'false');

    fireEvent.click(editButton);
    expect(editButton).toHaveAttribute('aria-pressed', 'true');
  });

  it('should announce drag hint to screen readers', () => {
    renderWithIntl(<QuickActions actions={mockActions} />);

    const editButton = screen.getByLabelText('Edit urutan aksi cepat');
    fireEvent.click(editButton);

    const dragHint = screen.getByText(/tombol panah atau tombol naik\/turun/);
    expect(dragHint).toBeInTheDocument();
    expect(dragHint.closest('[role="status"]')).toBeInTheDocument();
    expect(dragHint.closest('[aria-live="polite"]')).toBeInTheDocument();
  });

  it('has no dead view-all footer (wired or removed, A-04)', () => {
    const { container } = renderWithIntl(<QuickActions actions={mockActions} />);

    expect(container.querySelector('[data-testid="view-all-features-button"]')).toBeNull();
  });

  it('should be keyboard navigable', () => {
    const onReorder = vi.fn();
    renderWithIntl(<QuickActions actions={mockActions} onReorder={onReorder} />);

    const transferLink = screen.getByLabelText('Transfer uang ke akun lain');
    const qrisLink = screen.getByLabelText('Pembayaran QRIS');

    expect(transferLink.tagName).toBe('A');
    expect(transferLink).toHaveAttribute('href', '/transfer');
    expect(transferLink).not.toHaveAttribute('draggable');

    expect(qrisLink.tagName).toBe('A');
    expect(qrisLink).toHaveAttribute('href', '/qris');

    fireEvent.click(screen.getByLabelText('Edit urutan aksi cepat'));
    fireEvent.keyDown(screen.getByTestId('quick-action-transfer'), { key: 'ArrowDown' });

    expect(onReorder).toHaveBeenCalledTimes(1);
    expect(onReorder.mock.calls[0][0].map((a: { id: string }) => a.id)).toEqual(['qris', 'transfer']);
  });
});
