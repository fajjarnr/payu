import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Fraud Monitoring | PayU Digital Banking',
};

export default function FraudLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
