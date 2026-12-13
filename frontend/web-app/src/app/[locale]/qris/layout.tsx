import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Bayar QRIS | PayU Digital Banking',
};

export default function QrisLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
