import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Syarat dan Ketentuan | PayU Digital Banking',
};

export default function LegalTermsLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
