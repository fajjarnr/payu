import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Customer Service | PayU Digital Banking',
};

export default function CustomersLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
