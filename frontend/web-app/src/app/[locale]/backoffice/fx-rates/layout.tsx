import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'FX Rates | PayU Digital Banking',
};

export default function FxRatesLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
