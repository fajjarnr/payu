import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Legal | PayU Digital Banking',
};

export default function LegalLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
