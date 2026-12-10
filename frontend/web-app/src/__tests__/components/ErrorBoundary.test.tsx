import React from 'react';
import { render, screen } from '@testing-library/react';
import { vi } from 'vitest';
import { ErrorBoundary } from '@/components/ErrorBoundary';

describe('ErrorBoundary', () => {
 const ThrowError = ({ shouldThrow }: { shouldThrow: boolean }) => {
  if (shouldThrow) {
   throw new Error('Test error');
  }
  return <div>No error</div>;
 };

 it('renders children when there is no error', () => {
  render(
    <ErrorBoundary>
     <ThrowError shouldThrow={false} />
    </ErrorBoundary>
  );
  expect(screen.getByText('No error')).toBeInTheDocument();
 });

 it('catches and displays error when child component throws', () => {
  const consoleSpy = vi.spyOn(console, 'error').mockImplementation(() => {});

  render(
    <ErrorBoundary>
     <ThrowError shouldThrow={true} />
    </ErrorBoundary>
  );

  expect(screen.getByText('Ada yang tidak berjalan')).toBeInTheDocument();
  expect(screen.getByText(/layanan sedang sibuk/i)).toBeInTheDocument();
  expect(screen.getByText('Muat Ulang Halaman')).toBeInTheDocument();

  consoleSpy.mockRestore();
 });

 it('displays custom fallback when provided', () => {
  const fallback = <div>Custom error fallback</div>;
  const consoleSpy = vi.spyOn(console, 'error').mockImplementation(() => {});

  render(
    <ErrorBoundary fallback={fallback}>
     <ThrowError shouldThrow={true} />
    </ErrorBoundary>
  );

  expect(screen.getByText('Custom error fallback')).toBeInTheDocument();
  expect(screen.queryByText('Ada yang tidak berjalan')).not.toBeInTheDocument();

  consoleSpy.mockRestore();
 });
});
