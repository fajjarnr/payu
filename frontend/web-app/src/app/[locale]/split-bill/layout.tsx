import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Split Bill | PayU Digital Banking',
};

export default function SplitBillLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
