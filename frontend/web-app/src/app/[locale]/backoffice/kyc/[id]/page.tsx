'use client';

import { useState } from 'react';
import { flushSync } from 'react-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { BackofficeService, BackofficeKycStatus } from '@/services';
import { useParams } from 'next/navigation';
import { useRouter, createLocaleHref } from '@/lib/navigation';
import { Alert, Button, Card, Descriptions, Flex, Input, Space, Typography } from 'antd';
import { CheckCircle2 } from '@/components/icons';
import { LoadingState } from '@/components/LoadingState';
import { withViewTransition } from '@/lib/motion';

export default function KycReviewDetailPage() {
 const { id } = useParams() as { id: string };
 const router = useRouter();
 const queryClient = useQueryClient();
 const [decisionNotes, setDecisionNotes] = useState('');
 const [decision, setDecision] = useState<{
  status: BackofficeKycStatus;
  notes: string;
  at: string;
 } | null>(null);

 const { data: review, isLoading } = useQuery({
  queryKey: ['kyc-review', id],
  queryFn: () => BackofficeService.getKycReview(id),
 });

 const mutation = useMutation({
  mutationFn: (status: BackofficeKycStatus) =>
   BackofficeService.reviewKyc(id, { status, notes: decisionNotes }),
  onSuccess: (_data, status) => {
   queryClient.invalidateQueries({ queryKey: ['kyc-reviews'] });
   queryClient.invalidateQueries({ queryKey: ['kyc-review', id] });
   withViewTransition(() =>
    flushSync(() =>
     setDecision({
      status,
      notes: decisionNotes.trim(),
      at: new Date().toLocaleString('id-ID', {
       day: 'numeric',
       month: 'short',
       hour: '2-digit',
       minute: '2-digit',
      }),
     }),
    ),
   );
  },
 });

 if (isLoading) {
  return <LoadingState variant="spinner" />;
 }

 if (!review) {
  return (
    <Space orientation="vertical" size={16}>
      <Typography.Text data-testid="not-found">Review tidak ditemukan</Typography.Text>
      <Button href={createLocaleHref("/backoffice/kyc")}>
        Kembali ke daftar
      </Button>
    </Space>
  );
 }

 return (
  <Space orientation="vertical" size={24} style={{ width: '100%' }}>
   <Card
     title={<Typography.Title level={4} style={{ margin: 0 }}>Detail Pengajuan KYC</Typography.Title>}
     extra={<Typography.Text type="secondary">{review.fullName} - {review.userId}</Typography.Text>}
   >
    <Descriptions column={1} bordered>
     <Descriptions.Item label="Jenis Dokumen">{review.documentType}</Descriptions.Item>
     <Descriptions.Item label="Nomor Dokumen">{review.documentNumber}</Descriptions.Item>
     <Descriptions.Item label="Alamat">{review.address}</Descriptions.Item>
     <Descriptions.Item label="Nomor Telepon">{review.phoneNumber}</Descriptions.Item>
     <Descriptions.Item label="Gambar Dokumen">
       {/* In a real app, use next/image and handle auth/signed URLs */}
       <a href={review.documentUrl} target="_blank" rel="noopener noreferrer" style={{ color: 'var(--ant-color-primary)' }}>
        Lihat Dokumen
       </a>
     </Descriptions.Item>
     <Descriptions.Item label="Status Saat Ini">{review.status}</Descriptions.Item>
    </Descriptions>
   </Card>

   {decision && (
    <Card style={{ viewTransitionName: 'kyc-decision' }}>
     <div
      role="status"
      aria-live="polite"
      className="animate-receipt-unfold"
      style={{ textAlign: 'center', padding: '8px 0' }}
     >
      <div
       className="animate-seal-lock"
       style={{
        width: 72,
        height: 72,
        margin: '0 auto 16px',
        borderRadius: '50%',
        background: 'var(--ant-color-primary-bg)',
        display: 'grid',
        placeItems: 'center',
       }}
      >
       <CheckCircle2
        style={{ width: 32, height: 32, color: 'var(--ant-color-primary-text)' }}
       />
      </div>
      <Typography.Title level={3} style={{ marginBottom: 4 }}>
       {decision.status === BackofficeKycStatus.APPROVED
        ? 'Pengajuan disetujui'
        : decision.status === BackofficeKycStatus.REJECTED
         ? 'Pengajuan ditolak'
         : 'Info tambahan diminta'}
      </Typography.Title>
      {decision.notes && (
       <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8 }}>
        {decision.notes}
       </Typography.Text>
      )}
      <Typography.Text type="secondary" style={{ display: 'block', fontSize: 12 }}>
       {decision.at}
      </Typography.Text>
      <Button
       type="primary"
       style={{ marginTop: 20 }}
       onClick={() => router.push('/backoffice/kyc')}
      >
       Kembali ke daftar
      </Button>
     </div>
    </Card>
   )}

   {!decision && review.status === BackofficeKycStatus.PENDING && (
    <Card
     style={{ viewTransitionName: 'kyc-decision' }}
     title={<Typography.Title level={4} style={{ margin: 0 }}>Ambil Keputusan</Typography.Title>}
    >
    <Space orientation="vertical" size={16} style={{ width: '100%' }}>
     {mutation.isError && (
      <Alert
       type="error"
       showIcon
       title="Gagal memproses keputusan KYC. Silakan coba lagi."
      />
     )}
     <Space orientation="vertical" size={4} style={{ width: '100%' }}>
      <Typography.Text strong>Catatan</Typography.Text>
       <Input.TextArea
        id="notes"
        rows={3}
        value={decisionNotes}
        onChange={(e) => setDecisionNotes(e.target.value)}
       />
      </Space>
      <Flex gap={12} wrap>
       <Button
        type="primary"
        onClick={() => mutation.mutate(BackofficeKycStatus.APPROVED)}
        loading={mutation.isPending && mutation.variables === BackofficeKycStatus.APPROVED}
        disabled={mutation.isPending}
       >
        Setujui
       </Button>
       <Button
        danger
        onClick={() => mutation.mutate(BackofficeKycStatus.REJECTED)}
        loading={mutation.isPending && mutation.variables === BackofficeKycStatus.REJECTED}
        disabled={mutation.isPending}
       >
        Tolak
       </Button>
       <Button
        onClick={() => mutation.mutate(BackofficeKycStatus.REQUIRES_ADDITIONAL_INFO)}
        loading={mutation.isPending && mutation.variables === BackofficeKycStatus.REQUIRES_ADDITIONAL_INFO}
        disabled={mutation.isPending}
       >
        Minta Informasi
       </Button>
      </Flex>
     </Space>
    </Card>
   )}
  </Space>
 );
}
