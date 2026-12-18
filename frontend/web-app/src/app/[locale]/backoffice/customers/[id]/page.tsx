'use client';

import { useState } from 'react';
import { flushSync } from 'react-dom';
import { createLocaleHref } from '@/lib/navigation';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { BackofficeService, CustomerCaseStatus } from '@/services';
import { useParams } from 'next/navigation';
import { Alert, Button, Card, Descriptions, Flex, Input, Select, Space, Typography } from 'antd';
import { CheckCircle2 } from '@/components/icons';
import { LoadingState } from '@/components/LoadingState';
import { withViewTransition } from '@/lib/motion';

export default function CustomerCaseDetailPage() {
 const { id } = useParams() as { id: string };
 const queryClient = useQueryClient();
 const [updateNotes, setUpdateNotes] = useState('');
 const [newStatus, setNewStatus] = useState<CustomerCaseStatus | ''>('');
 const [updateReceipt, setUpdateReceipt] = useState<{
  status: CustomerCaseStatus;
  notes: string;
  at: string;
 } | null>(null);

 const { data: customerCase, isLoading } = useQuery({
  queryKey: ['customer-case', id],
  queryFn: () => BackofficeService.getCustomerCase(id),
 });

 const mutation = useMutation({
  mutationFn: (status: CustomerCaseStatus) =>
   BackofficeService.updateCustomerCase(id, { status, notes: updateNotes }),
  onSuccess: (_data, status) => {
   queryClient.invalidateQueries({ queryKey: ['customer-cases'] });
   queryClient.invalidateQueries({ queryKey: ['customer-case', id] });
   withViewTransition(() =>
    flushSync(() => {
     setUpdateReceipt({
      status,
      notes: updateNotes.trim(),
      at: new Date().toLocaleString('id-ID', {
       day: 'numeric',
       month: 'short',
       hour: '2-digit',
       minute: '2-digit',
      }),
     });
     setUpdateNotes('');
     setNewStatus('');
    }),
   );
  },
 });

 if (isLoading) {
  return <LoadingState variant="spinner" />;
 }

 if (!customerCase) {
  return (
    <Space orientation="vertical" size={16}>
      <Typography.Text data-testid="not-found">Kasus tidak ditemukan</Typography.Text>
      <Button href={createLocaleHref("/backoffice/customers")}>
        Kembali ke daftar
      </Button>
    </Space>
  );
 }

 return (
  <Space orientation="vertical" size={24} style={{ width: '100%' }}>
   <Card
     title={<Typography.Title level={4} style={{ margin: 0 }}>Tiket Nasabah: {customerCase.caseNumber}</Typography.Title>}
     extra={<Typography.Text type="secondary">{customerCase.subject}</Typography.Text>}
   >
    <Descriptions column={1} bordered>
     <Descriptions.Item label="ID Pengguna">{customerCase.userId}</Descriptions.Item>
     <Descriptions.Item label="Jenis Kasus">{customerCase.caseType}</Descriptions.Item>
     <Descriptions.Item label="Prioritas">{customerCase.priority}</Descriptions.Item>
     <Descriptions.Item label="Deskripsi"><Typography.Text style={{ whiteSpace: 'pre-wrap' }}>{customerCase.description}</Typography.Text></Descriptions.Item>
     <Descriptions.Item label="Status Saat Ini">{customerCase.status}</Descriptions.Item>
     <Descriptions.Item label="Catatan Terbaru">{customerCase.notes}</Descriptions.Item>
    </Descriptions>
   </Card>

   {updateReceipt ? (
    <Card style={{ viewTransitionName: 'case-update' }}>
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
       Status kasus diperbarui: {updateReceipt.status}
      </Typography.Title>
      {updateReceipt.notes && (
       <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8 }}>
        {updateReceipt.notes}
       </Typography.Text>
      )}
      <Typography.Text type="secondary" style={{ display: 'block', fontSize: 12 }}>
       {updateReceipt.at}
      </Typography.Text>
      <Button
       style={{ marginTop: 20 }}
       onClick={() =>
        withViewTransition(() =>
         flushSync(() => setUpdateReceipt(null)),
        )
       }
      >
       Perbarui lagi
      </Button>
     </div>
    </Card>
   ) : (
   <Card
    style={{ viewTransitionName: 'case-update' }}
    title={<Typography.Title level={4} style={{ margin: 0 }}>Perbarui Kasus</Typography.Title>}
   >
    <Space orientation="vertical" size={16} style={{ width: '100%' }}>
     {mutation.isError && (
      <Alert
       type="error"
       showIcon
       title="Gagal memperbarui kasus. Silakan coba lagi."
      />
     )}
     <Space orientation="vertical" size={4} style={{ width: '100%' }}>
      <Typography.Text strong>Status Baru</Typography.Text>
      <Select
       id="status"
       style={{ width: '100%' }}
       value={newStatus || undefined}
       placeholder="Pilih Status"
       onChange={(value) => setNewStatus(value as CustomerCaseStatus)}
       options={Object.values(CustomerCaseStatus).map((s) => ({ value: s, label: s }))}
      />
     </Space>
     <Space orientation="vertical" size={4} style={{ width: '100%' }}>
      <Typography.Text strong>Catatan</Typography.Text>
      <Input.TextArea
       id="notes"
       rows={3}
       value={updateNotes}
       onChange={(e) => setUpdateNotes(e.target.value)}
      />
     </Space>
     <Flex>
      <Button
       type="primary"
       onClick={() => {
        if (newStatus) {
          mutation.mutate(newStatus as CustomerCaseStatus)
        }
       }}
        loading={mutation.isPending}
        disabled={mutation.isPending || !newStatus}
      >
       Perbarui Kasus
       </Button>
     </Flex>
    </Space>
   </Card>
   )}
  </Space>
 );
}
