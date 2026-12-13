import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Registrasi Merchant | PayU Digital Banking',
};

export default function MerchantRegisterLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
