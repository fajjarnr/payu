'use client';

import type { ComponentType, CSSProperties } from 'react';
import { Card, Col, Flex, Row, Typography } from 'antd';

export interface StatItem {
  label: string;
  value: string;
  icon: ComponentType<{ style?: CSSProperties }>;
  foot?: string;
  tone?: 'default' | 'warn' | 'danger';
}

const toneStyles: Record<
  NonNullable<StatItem['tone']>,
  { background: string; color: string }
> = {
  default: {
    background: 'var(--ant-color-primary-bg)',
    color: 'var(--ant-color-primary-text)',
  },
  warn: {
    background: 'var(--ant-color-warning-bg)',
    color: 'var(--ant-color-warning-text)',
  },
  danger: {
    background: 'var(--ant-color-error-bg)',
    color: 'var(--ant-color-error)',
  },
};

export default function StatCards({ stats }: { stats: StatItem[] }) {
  return (
    <Row gutter={[16, 16]}>
      {stats.map((stat, i) => {
        const tone = toneStyles[stat.tone ?? 'default'];
        return (
          <Col key={i} xs={24} sm={12} xl={6}>
            <Card
              style={{ height: '100%', borderRadius: 16 }}
              styles={{ body: { padding: '18px 20px' } }}
            >
              <Flex vertical gap={8}>
                <Flex align="center" justify="space-between" gap={12}>
                  <Typography.Text
                    strong
                    style={{
                      fontSize: 13,
                      fontWeight: 500,
                      color: 'var(--ant-color-text-secondary)',
                    }}
                  >
                    {stat.label}
                  </Typography.Text>
                  <span
                    style={{
                      width: 34,
                      height: 34,
                      borderRadius: 8,
                      display: 'grid',
                      placeItems: 'center',
                      flexShrink: 0,
                      background: tone.background,
                      color: tone.color,
                    }}
                  >
                    <stat.icon style={{ fontSize: 18 }} />
                  </span>
                </Flex>
                <div
                  key={stat.value}
                  className="animate-amount-settle"
                  style={{
                    fontSize: 28,
                    fontWeight: 600,
                    letterSpacing: '-0.035em',
                    lineHeight: 1.15,
                    fontVariantNumeric: 'tabular-nums',
                  }}
                >
                  {stat.value}
                </div>
                {stat.foot ? (
                  <Typography.Text
                    type="secondary"
                    style={{ fontSize: 12 }}
                  >
                    {stat.foot}
                  </Typography.Text>
                ) : null}
              </Flex>
            </Card>
          </Col>
        );
      })}
    </Row>
  );
}
