import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Partners | PayU Digital Banking',
};

export default function PartnersLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
