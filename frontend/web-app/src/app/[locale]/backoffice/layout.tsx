import type { Metadata } from 'next';
import BackofficeShell from './_components/BackofficeShell';

export const metadata: Metadata = {
  title: 'Command Center | PayU Digital Banking',
};

export default function BackofficeLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return <BackofficeShell>{children}</BackofficeShell>;
}
