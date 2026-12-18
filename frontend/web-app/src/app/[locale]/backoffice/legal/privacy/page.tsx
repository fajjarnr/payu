'use client';

import { useTranslations } from 'next-intl';
import { Download, Edit, Lock, Shield } from '@/components/icons';
import { Button, Card, Col, Empty, Flex, Row, Table, Tag, Typography } from 'antd';
import type { TableColumnsType } from 'antd';
import PageHeader from '@/components/PageHeader';
import PanelTitle from '../../_components/PanelTitle';

type DataMappingRow = {
  id: string;
  field: string;
  classification: string;
  storage: string;
  retention: string;
  encryption: string;
};

const PRIVACY_SECTION_KEYS = [
  'dataCollectedTitle',
  'purposeTitle',
  'rightsTitle',
  'retentionTitle',
] as const;

export default function BackofficeLegalPrivacyPage() {
  const t = useTranslations('backoffice');

  // The BFF exposes no legal-document or data-catalog endpoint. These panels
  // reproduce the approved composition and stay empty until real data exists.
  const mappingColumns: TableColumnsType<DataMappingRow> = [
    { key: 'field', title: t('legalPrivacy.columnField'), dataIndex: 'field' },
    {
      key: 'classification',
      title: t('legalPrivacy.columnClassification'),
      dataIndex: 'classification',
    },
    {
      key: 'storage',
      title: t('legalPrivacy.columnStorage'),
      dataIndex: 'storage',
    },
    {
      key: 'retention',
      title: t('legalPrivacy.columnRetention'),
      dataIndex: 'retention',
    },
    {
      key: 'encryption',
      title: t('legalPrivacy.columnEncryption'),
      dataIndex: 'encryption',
    },
  ];

  return (
    <Flex vertical gap={24} style={{ width: '100%' }}>
      <PageHeader
        title={t('legalPrivacy.title')}
        subtitle={t('legalPrivacy.subtitle')}
      />

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={16}>
          <Card
            className="payu-participant-row"
            style={{ borderRadius: 24, height: '100%', viewTransitionName: 'legal-policy-card' }}
            title={
              <PanelTitle
                title={t('legalPrivacy.privacyPolicyTitle')}
                subtitle={t('legalPrivacy.noPublishedVersion')}
              />
            }
            extra={<Tag>{t('legal.notAvailable')}</Tag>}
          >
            <Flex vertical gap={16}>
              {PRIVACY_SECTION_KEYS.map((section) => (
                <Flex key={section} vertical gap={4}>
                  <Typography.Text strong style={{ fontSize: 14 }}>
                    {t(`legalPrivacy.${section}`)}
                  </Typography.Text>
                  <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                    {t('legalPrivacy.policyTextEmpty')}
                  </Typography.Text>
                </Flex>
              ))}
              <Flex
                align="center"
                gap={8}
                style={{
                  padding: 12,
                  borderRadius: 8,
                  background: 'var(--ant-color-info-bg)',
                  color: 'var(--ant-color-info-text)',
                }}
              >
                <Lock style={{ fontSize: 16 }} />
                <Typography.Text style={{ fontSize: 13 }}>
                  {t('legalPrivacy.officialPolicyNote')}
                </Typography.Text>
              </Flex>
            </Flex>
          </Card>
        </Col>

        <Col xs={24} xl={8}>
          <Flex vertical gap={16} style={{ height: '100%' }}>
            <Card
              className="payu-participant-row"
              title={<PanelTitle title={t('legalPrivacy.vulnerabilityTitle')} />}
              style={{ borderRadius: 24, viewTransitionName: 'legal-vulnerability-card' }}
            >
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={t('legalPrivacy.vulnerabilityEmpty')}
              />
            </Card>
            <Card
              className="payu-participant-row"
              title={<PanelTitle title={t('legalPrivacy.dataRequestsTitle')} />}
              extra={<Tag>{t('legal.none')}</Tag>}
              style={{ borderRadius: 24, viewTransitionName: 'legal-data-requests-card' }}
            >
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={t('legalPrivacy.dataRequestsEmpty')}
              />
            </Card>
          </Flex>
        </Col>
      </Row>

      <Card
        className="payu-participant-row"
        title={
          <PanelTitle
            title={t('legalPrivacy.mappingTitle')}
            subtitle={t('legalPrivacy.mappingSub')}
          />
        }
        style={{ borderRadius: 24, viewTransitionName: 'legal-mapping-card' }}
        styles={{ body: { padding: 0, overflow: 'hidden' } }}
      >
        <Table<DataMappingRow>
          columns={mappingColumns}
          dataSource={[]}
          rowKey="id"
          pagination={false}
          scroll={{ x: 'max-content' }}
          locale={{
            emptyText: (
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={t('legalPrivacy.mappingEmpty')}
              />
            ),
          }}
        />
      </Card>

      <Flex gap={12} wrap>
        <Button
          size="small"
          icon={<Download style={{ fontSize: 16 }} />}
          disabled
          aria-label={t('legalPrivacy.download')}
        >
          {t('legalPrivacy.download')}
        </Button>
        <Button
          size="small"
          type="primary"
          icon={<Edit style={{ fontSize: 16 }} />}
          disabled
          aria-label={t('legalPrivacy.proposeChange')}
        >
          {t('legalPrivacy.proposeChange')}
        </Button>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          <Shield style={{ fontSize: 14 }} /> {t('legalPrivacy.actionsHint')}
        </Typography.Text>
      </Flex>
    </Flex>
  );
}
