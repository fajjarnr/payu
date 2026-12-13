import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Transfer Terjadwal | PayU Digital Banking',
};

export default function ScheduledTransfersLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
