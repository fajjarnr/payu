import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Campaigns | PayU Digital Banking',
};

export default function CampaignsLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
