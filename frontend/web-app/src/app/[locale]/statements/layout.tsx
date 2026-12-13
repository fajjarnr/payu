import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Laporan | PayU Digital Banking',
};

export default function StatementsLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
