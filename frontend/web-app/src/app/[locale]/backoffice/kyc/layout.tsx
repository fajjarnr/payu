import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'KYC Reviews | PayU Digital Banking',
};

export default function KycLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
