import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Merchant | PayU Digital Banking',
};

export default function MerchantLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
