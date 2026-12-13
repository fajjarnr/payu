import type { Metadata } from "next";
import { SilentRefreshProvider } from '@/components/auth/SilentRefreshProvider';

export const metadata: Metadata = {
  title: "Exchange | PayU Digital Banking",
  description: "Konversi mata uang secara real-time. Tukar IDR, USD, EUR, SGD, JPY, GBP, AUD, dan CNY.",
  robots: {
    index: false,
    follow: false,
  },
};

export default function ExchangePageLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return <SilentRefreshProvider>{children}</SilentRefreshProvider>;
}
