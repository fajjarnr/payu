"use client";

import { useTranslations } from "next-intl";
import dynamic from "next/dynamic";
import {
  useLogout,
  useBalance,
  useUserMetrics,
  useSpendingTrends,
  useCashFlow,
} from "@/hooks";
import { useAuthStore } from "@/stores";
import DashboardLayout from "@/components/DashboardLayout";
import BalanceCard from "@/components/dashboard/BalanceCard";
import QuickActions from "@/components/dashboard/QuickActions";
import { Skeleton, Space, Typography } from "antd";
import { Link } from "@/lib/navigation";
import { SkipLink } from "@/lib/a11y";

// Below-the-fold activity stays lazy; everything else (carousel, health,
// insights, charts, investments, budget, offers, invest CTA, promo popup)
// lives on its own route — home answers "saldo + ada yang aneh?" and
// nothing else.
const TransferActivity = dynamic(
  () => import("@/components/dashboard/TransferActivity"),
  {
    loading: () => (
      <Skeleton
        active
        title={false}
        paragraph={{ rows: 4 }}
        style={{ height: 200 }}
      />
    ),
  },
);

export default function Home() {
  const logout = useLogout();
  const user = useAuthStore((state) => state.user);
  const t = useTranslations();

  const handleLogout = () => {
    logout.mutate();
  };

  const username = user?.fullName || t("common.user");

  return <Dashboard username={username} handleLogout={handleLogout} />;
}

function Dashboard({
  username,
  handleLogout,
}: {
  username: string;
  handleLogout: () => void;
}) {
  const accountId = useAuthStore((state) => state.accountId);
  const t = useTranslations();
  // FE-AUDIT-006: analytics events are keyed by account_id (backend BUG-AUTH-013),
  // so queries must use accountId — Keycloak sub returns zero rows.
  const { data: balance, isLoading: balanceLoading } = useBalance(
    accountId || undefined,
  );
  // Mounted, not rendered: FE-AUDIT-006 pins these queries to accountId;
  // dropping them would silently regress the event key.
  useUserMetrics(accountId || undefined);
  const { data: cashFlow } = useCashFlow(accountId || undefined);
  useSpendingTrends(accountId || undefined);

  return (
    <DashboardLayout username={username} onLogout={handleLogout}>
      {/* Accessibility Skip Link */}
      <SkipLink href="#main-content" />

      <div className="overflow-x-hidden">
        <Space orientation="vertical" size={24} style={{ width: '100%' }}>
          <header
            style={{
              display: 'flex',
              flexWrap: 'wrap',
              alignItems: 'flex-end',
              justifyContent: 'space-between',
              gap: 16,
            }}
          >
            <div>
              <Typography.Title level={1} style={{ margin: 0 }}>
                {t("nav.overview")}
              </Typography.Title>
              <Typography.Text type="secondary">
                {t("dashboard.overviewSubtitle")}
              </Typography.Text>
            </div>
            <Space size={8} wrap>
              <Link
                href="/transfer"
                className="payu-focus-ring"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  minHeight: 44,
                  padding: '0 18px',
                  borderRadius: 9999,
                  border: '1px solid var(--ant-color-border)',
                  fontWeight: 600,
                  fontSize: 14,
                }}
              >
                {t("dashboard.transfer")}
              </Link>
              <Link
                href="/statements"
                className="payu-focus-ring"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  minHeight: 44,
                  padding: '0 18px',
                  borderRadius: 9999,
                  border: '1px solid var(--ant-color-border-secondary)',
                  fontWeight: 600,
                  fontSize: 14,
                }}
              >
                {t("nav.statements")}
              </Link>
            </Space>
          </header>
          <div>
            {balanceLoading ? (
              <Skeleton
                active
                title={false}
                paragraph={{ rows: 4 }}
                style={{ height: 256 }}
              />
            ) : (
              <BalanceCard
                balance={balance?.balance ?? "0"}
                income={cashFlow?.income}
                expense={cashFlow?.expenses}
              />
            )}
          </div>

          {/* Next actions — the three money moves, nothing else */}
          <QuickActions maxActions={3} />

          {/* Ada yang aneh? — recent activity is the fraud check */}
          <TransferActivity />
        </Space>
      </div>
    </DashboardLayout>
  );
}
