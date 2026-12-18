'use client';

import { useTranslations } from 'next-intl';
import { createLocaleHref } from '@/lib/navigation';
import { FileText, Lock } from '@/components/icons';
import { Button, Card, Col, Empty, Flex, Row, Table, Tag, Typography } from 'antd';
import type { TableColumnsType } from 'antd';
import PageHeader from '@/components/PageHeader';
import PanelTitle from '../_components/PanelTitle';

type LegalDocumentRow = {
  id: string;
  title: string;
  status: string;
  version: string;
};

export default function BackofficeLegalPage() {
  const t = useTranslations('backoffice');

  // No legal-document API exists in the web BFF: these columns mirror the
  // approved composition only, with an honest empty state until documents are
  // served by a real endpoint.
  const columns: TableColumnsType<LegalDocumentRow> = [
    {
      key: 'document',
      title: t('legal.columnDocument'),
      render: (_, document) => (
        <Flex align="center" gap={12}>
          <span
            style={{
              width: 36,
              height: 36,
              borderRadius: 8,
              display: 'grid',
              placeItems: 'center',
              flexShrink: 0,
              background: 'var(--ant-color-primary-bg)',
              color: 'var(--ant-color-primary-text)',
            }}
          >
            <FileText style={{ fontSize: 18 }} />
          </span>
          <Flex vertical>
            <Typography.Text strong>{document.title}</Typography.Text>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {document.version}
            </Typography.Text>
          </Flex>
        </Flex>
      ),
    },
    {
      key: 'status',
      title: t('legal.columnStatus'),
      render: (_, document) => <Tag>{document.status}</Tag>,
    },
    {
      key: 'version',
      title: t('legal.columnVersion'),
      dataIndex: 'version',
    },
    {
      key: 'actions',
      title: t('legal.columnAction'),
      align: 'right',
      render: () => <Typography.Text type="secondary">-</Typography.Text>,
    },
  ];

  return (
    <Flex vertical gap={24} style={{ width: '100%' }}>
      <PageHeader
        title={t('legal.title')}
        subtitle={t('legal.subtitle')}
        actions={
          <Button href={createLocaleHref("/legal/terms")} size="small" type="link" icon={<FileText style={{ fontSize: 16 }} />}>
            {t('legal.publicTerms')}
          </Button>
        }
      />

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={16}>
          <Card
            className="payu-participant-row"
            style={{ borderRadius: 24, height: '100%', viewTransitionName: 'legal-documents-card' }}
            title={
              <PanelTitle
                title={t('legal.documentsTitle')}
                subtitle={t('legal.documentsSub')}
              />
            }
            extra={<Tag>{t('legal.notAvailable')}</Tag>}
            styles={{ body: { padding: 0, overflow: 'hidden' } }}
          >
            <Table<LegalDocumentRow>
              columns={columns}
              dataSource={[]}
              rowKey="id"
              pagination={false}
              scroll={{ x: 'max-content' }}
              locale={{
                emptyText: (
                  <Empty
                    description={t('legal.documentsEmpty')}
                    image={Empty.PRESENTED_IMAGE_SIMPLE}
                  />
                ),
              }}
            />
            <Flex
              justify="space-between"
              align="center"
              wrap="wrap"
              gap={8}
              style={{ padding: 24 }}
            >
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {t('legal.documentsNoneShown')}
              </Typography.Text>
              <Button href={createLocaleHref("/backoffice/legal/privacy")} type="link" size="small" icon={<Lock style={{ fontSize: 16 }} />}>
                {t('legal.privacyPolicy')}
              </Button>
            </Flex>
          </Card>
        </Col>

        <Col xs={24} xl={8}>
          <Card
            className="payu-participant-row"
            style={{ borderRadius: 24, height: '100%', viewTransitionName: 'legal-approval-card' }}
            title={<PanelTitle title={t('legal.approval')} />}
            extra={<Tag>{t('legal.none')}</Tag>}
          >
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={t('legal.approvalEmpty')}
            />
          </Card>
        </Col>
      </Row>
    </Flex>
  );
}
