import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Kebijakan Privasi | PayU Digital Banking',
};

export default function LegalPrivacyLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
