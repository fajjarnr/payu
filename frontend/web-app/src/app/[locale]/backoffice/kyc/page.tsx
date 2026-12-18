'use client';

import { useMemo, useState } from 'react';
import { flushSync } from 'react-dom';
import { createLocaleHref } from '@/lib/navigation';
import { withViewTransition } from '@/lib/motion';
import type { CSSProperties, ReactNode } from 'react';
import { useQuery } from '@tanstack/react-query';
import { BackofficeService, BackofficeKycStatus } from '@/services';
import type { KycReviewResponse } from '@/services';
import { Search, ChevronLeft, ChevronRight, Clock, CheckCircle2, FileText, BarChart3 } from '@/components/icons';
import { Avatar, Button, Card, Divider, Flex, Input, Select, Space, Table, Tag, Typography } from 'antd';
import type { TableColumnsType } from 'antd';
import PageHeader from '@/components/PageHeader';
import StatCards from '../_components/StatCards';
import PanelTitle from '../_components/PanelTitle';

function highlightMatch(text: string, query: string): ReactNode {
 const term = query.trim();
 if (!term) return text;
 const index = text.toLowerCase().indexOf(term.toLowerCase());
 if (index < 0) return text;
 return (
  <>
   {text.slice(0, index)}
   <mark
    style={{
     background: 'var(--ant-color-primary-bg)',
     color: 'var(--ant-color-primary-text)',
     padding: 0,
    }}
   >
    {text.slice(index, index + term.length)}
   </mark>
   {text.slice(index + term.length)}
  </>
 );
}

const labelStyle: CSSProperties = {
  fontSize: 12,
  fontWeight: 600,
  color: 'var(--ant-color-text-secondary)',
  textTransform: 'uppercase',
  letterSpacing: '0.1em',
};

export default function KycReviewsPage() {
 const [status, setStatus] = useState<string>('');
 const [page, setPage] = useState(0);
 const [search, setSearch] = useState('');

  const { data: rawReviews, isLoading, isError } = useQuery({
   queryKey: ['kyc-reviews', status, page],
   queryFn: () => BackofficeService.getKycReviews(status || undefined, page),
  });
  const reviews = useMemo(
   () => (Array.isArray(rawReviews) ? rawReviews : []),
   [rawReviews],
  );
  const changePage = (next: number) =>
    withViewTransition(() => flushSync(() => setPage(next)));
  const filteredReviews = useMemo(() => {
   const term = search.trim().toLowerCase();
   if (!term) return reviews;
   return reviews.filter((review) =>
    [review.fullName, review.userId, review.documentType, review.documentNumber, review.status].some(
     (value) => (value ?? '').toLowerCase().includes(term),
    ),
   );
  }, [reviews, search]);
  const pendingCount = reviews.filter((r) => r.status === BackofficeKycStatus.PENDING).length;
  const approvedCount = reviews.filter((r) => r.status === BackofficeKycStatus.APPROVED).length;
  const needsDocsCount = reviews.filter((r) => r.status === BackofficeKycStatus.REQUIRES_ADDITIONAL_INFO).length;
  const columns: TableColumnsType<KycReviewResponse> = [
    {
      key: 'customer',
      title: 'Nasabah',
      render: (_, review) => (
        <Flex align="center" gap={12}>
          <Avatar style={{ background: 'var(--ant-color-fill-tertiary)', color: 'var(--ant-color-text-secondary)' }}>
            {review.fullName.slice(0, 2).toUpperCase()}
          </Avatar>
          <Space orientation="vertical" size={0}>
            <Typography.Text strong style={{ fontSize: 14 }}>{highlightMatch(review.fullName, search)}</Typography.Text>
            <Typography.Text type="secondary" strong style={{ fontSize: 12, letterSpacing: '0.1em', textTransform: 'uppercase' }}>{highlightMatch(review.userId, search)}</Typography.Text>
          </Space>
        </Flex>
      ),
    },
    {
      key: 'document',
      title: 'Dokumen',
      render: (_, review) => (
        <Space orientation="vertical" size={0}>
          <Typography.Text strong style={{ fontSize: 14 }}>{highlightMatch(review.documentType, search)}</Typography.Text>
          <Typography.Text type="secondary" strong style={{ fontSize: 12, letterSpacing: '0.1em', textTransform: 'uppercase' }}>{highlightMatch(review.documentNumber, search)}</Typography.Text>
        </Space>
      ),
    },
    {
      key: 'date',
      title: 'Tanggal Kirim',
      render: (_, review) => (
        <Typography.Text type="secondary" strong style={{ fontSize: 12 }}>
          {new Date(review.createdAt).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })}
        </Typography.Text>
      ),
    },
    {
      key: 'status',
      title: 'Status',
      render: (_, review) => (
        <Tag color={review.status === BackofficeKycStatus.REJECTED ? 'red' : review.status === BackofficeKycStatus.APPROVED ? 'green' : 'gold'}>
          {review.status}
        </Tag>
      ),
    },
    {
      key: 'actions',
      title: 'Aksi',
      align: 'right',
      render: (_, review) => (
        <Button href={createLocaleHref(`/backoffice/kyc/${review.id}`)} type="text" size="small" icon={<ChevronRight style={{ fontSize: 16 }} />} aria-label={`Review ${review.fullName}`}>
          Review
        </Button>
      ),
    },
  ];

 return (
  <Space orientation="vertical" size={24} style={{ width: '100%' }}>
    <PageHeader
      title="KYC Reviews"
      subtitle="Verifikasi identitas nasabah baru."
      actions={<Tag color="gold">Tertunda: {isLoading ? '…' : pendingCount}</Tag>}
    />

    <StatCards
      stats={[
        { label: 'Menunggu', value: isLoading ? '…' : String(pendingCount), foot: 'SLA 4 jam', icon: Clock, tone: 'warn' },
        { label: 'Disetujui', value: isLoading ? '…' : String(approvedCount), foot: 'Halaman ini', icon: CheckCircle2 },
        { label: 'Perlu dokumen', value: isLoading ? '…' : String(needsDocsCount), foot: 'Dikirim ulang', icon: FileText, tone: 'danger' },
        { label: 'Total review', value: isLoading ? '…' : String(reviews.length), foot: `Halaman ${page + 1}`, icon: BarChart3 },
      ]}
    />

    <Card>
      <Flex gap={16} wrap>
        <Input
          aria-label="Cari nasabah atau nomor dokumen"
          placeholder="Cari nasabah atau nomor dokumen..."
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          allowClear
          prefix={<Search style={{ fontSize: 16, color: 'var(--ant-color-text-secondary)' }} />}
          style={{ flex: 1, minWidth: 200 }}
        />
        <Select
          aria-label="Filter status"
          value={status || undefined}
          placeholder="Semua Status"
          onChange={(value: string) =>
            withViewTransition(() => flushSync(() => setStatus(value ?? '')))
          }
          style={{ minWidth: 176 }}
          options={[{ value: '', label: 'Semua Status' }, ...Object.values(BackofficeKycStatus).map((s) => ({ value: s, label: s }))]}
        />
      </Flex>
    </Card>

    <Card
      title={<PanelTitle title="Antrean verifikasi" subtitle="Diurutkan dari pengajuan terlama" />}
      styles={{ body: { padding: 0, overflow: 'hidden' } }}
    >
      <div style={{ viewTransitionName: 'kyc-reviews-list' }}>
      <Table<KycReviewResponse>
        scroll={{ x: "max-content" }}
        columns={columns}
        dataSource={filteredReviews}
        rowKey="id"
        rowClassName={() => 'payu-participant-row'}
        pagination={false}
        loading={isLoading}
        locale={{ emptyText: isError ? 'Akses ditolak, hubungi administrator' : 'Tidak ada review ditemukan' }}
      />
      </div>
      <Divider style={{ margin: 0 }} />
      <Flex align="center" justify="space-between" style={{ padding: '24px 32px' }}>
        <Button
          onClick={() => changePage(Math.max(0, page - 1))}
          disabled={page === 0}
          icon={<ChevronLeft style={{ fontSize: 16 }} />}
        >
          Sebelumnya
        </Button>
        <Typography.Text aria-live="polite" type="secondary" strong style={labelStyle}>
          {search.trim() ? `${filteredReviews.length} dari ${reviews.length} review` : `Halaman ${page + 1}`}
        </Typography.Text>
        <Button
          onClick={() => changePage(page + 1)}
          disabled={reviews.length < 20}
        >
          Selanjutnya <ChevronRight style={{ fontSize: 16 }} />
        </Button>
      </Flex>
    </Card>
  </Space>
 );
}
