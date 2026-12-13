import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Compliance Audit | PayU Digital Banking',
};

export default function ComplianceLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
