'use client';

import { Progress, Typography, theme } from 'antd';
import { Sparkles, Crown } from '@/components/icons';
import { useUserSegment } from '@/hooks/useUserSegment';
import { useAuthStore, useUIStore } from '@/stores';
import clsx from 'clsx';
import { useTranslations } from 'next-intl';
import {
  BRAND_PANEL_FG,
  ON_BRAND,
  ON_LIME,
} from '@/theme/tokens';
interface PersonalizedGreetingProps {
  showTimeBased?: boolean;
  showSegment?: boolean;
  username?: string;
  className?: string;
}

export default function PersonalizedGreeting({
  showTimeBased = true,
  showSegment = true,
  username,
  className,
}: PersonalizedGreetingProps) {
  const t = useTranslations('dashboard');
  const user = useAuthStore((state) => state.user);
  const { token } = theme.useToken();
  const { currentTier, isVIP } = useUserSegment(user?.id);

  // FigCraft topbar: "Selamat <waktu>, <nama>" in sentence case.
  const getTimeBasedGreeting = () => {
    const hour = new Date().getHours();
    if (hour < 12) return t('welcome_morning');
    if (hour < 15) return t('welcome_afternoon');
    if (hour < 18) return t('welcome_evening');
    return t('welcome_night');
  };

  // The catalog title-cases the time word; the design uses sentence case.
  const timeLabel = getTimeBasedGreeting().replace(/\s\S+$/, (word) => word.toLowerCase());
  const firstName = user?.fullName?.trim().split(' ')[0] || username?.trim().split(' ')[0] || 'User';

  const getSegmentGreeting = () => {
    if (!currentTier) return '';
    switch (currentTier) {
      case 'VIP': return t('tier_vip');
      case 'DIAMOND': return t('tier_diamond');
      case 'PLATINUM': return t('tier_platinum');
      case 'GOLD': return t('tier_gold');
      case 'SILVER': return t('tier_silver');
      case 'BRONZE': return t('tier_bronze');
      default: return '';
    }
  };

  const segmentGreeting = getSegmentGreeting();

  return (
    <div className={clsx('space-y-1', className)}>
      <div className="flex min-w-0 flex-wrap items-center gap-3">
        <Typography.Text
          className="truncate"
          style={{ color: token.colorText, fontSize: 'inherit', fontWeight: 'inherit' }}
        >
          {showTimeBased ? `${timeLabel}, ` : ''}{firstName}
        </Typography.Text>

        {showSegment && isVIP && (
          <span
            key={segmentGreeting}
            className="animate-amount-settle inline-flex items-center gap-2 px-3 py-1 rounded-full"
            style={{ background: `linear-gradient(135deg, ${token.colorWarning}, ${token.colorError})`, color: BRAND_PANEL_FG }}
          >
            <Crown className="h-3.5 w-3.5" aria-hidden="true" />
            <span className="text-xs font-semibold tracking-[0.1em] uppercase">
              {segmentGreeting}
            </span>
          </span>
        )}
      </div>
    </div>
  );
}

interface PersonalizedWelcomeBannerProps {
  className?: string;
}

export function PersonalizedWelcomeBanner({ className }: PersonalizedWelcomeBannerProps) {
  const { token } = theme.useToken();
  const t = useTranslations('dashboard');
  const tc = useTranslations('common');
  const user = useAuthStore((state) => state.user);
  const onPrimary = useUIStore((s) => s.theme === 'dark') ? ON_LIME : ON_BRAND;
  const { currentTier, isVIP, progressToNext, nextTier } = useUserSegment(user?.id);
  const firstName = user?.fullName?.split(' ')[0];
  const getWelcomeMessage = () => {
    if (isVIP) {
      return {
        title: t('welcomeBack', { name: firstName || t('tier_vip') }),
        subtitle: t('welcomeVipSubtitle'),
        gradient: `linear-gradient(135deg, ${token.colorWarning}, ${token.colorError})`,
        // White on amber/red passes AA; the lime branch needs ink (F-06).
        onColor: BRAND_PANEL_FG,
      };
    }
    if (currentTier === 'GOLD') {
      return {
        title: t('welcomeHello', { name: firstName || t('tier_gold') }),
        subtitle: t('welcomeGoldSubtitle'),
        gradient: `linear-gradient(135deg, ${token.colorWarning}, ${token.colorWarningActive})`,
        onColor: BRAND_PANEL_FG,
      };
    }
    return {
      title: t('welcomeGeneric', { name: firstName || tc('user') }),
      subtitle: progressToNext && nextTier
        ? t('welcomeProgress', { percent: progressToNext.toFixed(0), tier: nextTier })
        : t('welcomeOffers'),
      gradient: `linear-gradient(135deg, ${token.colorPrimary}, ${token.colorPrimaryActive})`,
      onColor: onPrimary,
    };
  };

  const welcome = getWelcomeMessage();

  return (
    <div
      className={clsx('payu-participant-row rounded-3xl p-6 relative overflow-hidden', className)}
      style={{ background: welcome.gradient, color: welcome.onColor, viewTransitionName: 'personalized-welcome-banner' }}
    >
      <div className="relative z-10">
        <div className="flex items-center gap-2 mb-2">
          <Sparkles className="h-4 w-4" />
          <Typography.Text style={{ fontSize: 12, fontWeight: 600, letterSpacing: '0.1em', color: welcome.onColor }}>
            {t('personalizedExperience')}
          </Typography.Text>
        </div>

        <Typography.Title
          level={2}
          key={welcome.title}
          className="animate-amount-settle text-xl sm:text-2xl font-semibold"
          style={{ margin: '0 0 8px', color: welcome.onColor }}
        >
          {welcome.title}
        </Typography.Title>

        <Typography.Paragraph
          style={{ marginBottom: 16, fontSize: 14, maxWidth: 576, color: welcome.onColor }}
        >
          {welcome.subtitle}
        </Typography.Paragraph>

        {progressToNext && nextTier && !isVIP && (
          <div className="max-w-md">
            <div className="flex items-center justify-between mb-2">
              <Typography.Text style={{ fontSize: 12, fontWeight: 600, color: welcome.onColor }}>
                {t('progressTo', { tier: nextTier })}
              </Typography.Text>
              <Typography.Text style={{ fontSize: 12, fontWeight: 600, color: welcome.onColor }}>
                {progressToNext.toFixed(0)}%
              </Typography.Text>
            </div>
            <Progress
              className="payu-goal-progress"
              percent={progressToNext}
              showInfo={false}
              strokeColor={token.colorBgElevated}
              railColor={token.colorFillSecondary}
              size={['100%', 8]}
            />
          </div>
        )}
      </div>
    </div>
  );
}
