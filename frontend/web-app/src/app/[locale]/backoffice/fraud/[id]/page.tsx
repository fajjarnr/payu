'use client';

import { useState } from 'react';
import { flushSync } from 'react-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { BackofficeService, FraudCaseStatus } from '@/services';
import { useParams } from 'next/navigation';
import { useRouter, createLocaleHref } from '@/lib/navigation';
import { Button, Card, Descriptions, Flex, Input, Space, Typography } from 'antd';
import { CheckCircle2 } from '@/components/icons';
import { LoadingState } from '@/components/LoadingState';
import { withViewTransition } from '@/lib/motion';

export default function FraudCaseDetailPage() {
 const { id } = useParams() as { id: string };
 const router = useRouter();
 const queryClient = useQueryClient();
 const [decisionNotes, setDecisionNotes] = useState('');
 const [decision, setDecision] = useState<{
  status: FraudCaseStatus;
  notes: string;
  at: string;
 } | null>(null);

 const { data: fraudCase, isLoading } = useQuery({
  queryKey: ['fraud-case', id],
  queryFn: () => BackofficeService.getFraudCase(id),
 });

 const mutation = useMutation({
  mutationFn: (status: FraudCaseStatus) =>
   BackofficeService.resolveFraudCase(id, { status, notes: decisionNotes }),
  onSuccess: (_data, status) => {
   queryClient.invalidateQueries({ queryKey: ['fraud-cases'] });
   queryClient.invalidateQueries({ queryKey: ['fraud-case', id] });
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

 if (!fraudCase) {
  return (
    <Space orientation="vertical" size={16}>
      <Typography.Text data-testid="not-found">Kasus tidak ditemukan</Typography.Text>
      <Button href={createLocaleHref("/backoffice/fraud")}>
        Kembali ke daftar
      </Button>
    </Space>
  );
 }

 return (
  <Space orientation="vertical" size={24} style={{ width: '100%' }}>
   <Card
     title={<Typography.Title level={4} style={{ margin: 0 }}>Fraud Case Details</Typography.Title>}
     extra={<Typography.Text type="secondary">Case ID: {fraudCase.id}</Typography.Text>}
   >
    <Descriptions column={1} bordered>
     <Descriptions.Item label="User ID">{fraudCase.userId}</Descriptions.Item>
     <Descriptions.Item label="Account Number">{fraudCase.accountNumber}</Descriptions.Item>
     <Descriptions.Item label="Transaction ID">{fraudCase.transactionId}</Descriptions.Item>
     <Descriptions.Item label="Transaction Amount">{fraudCase.amount}</Descriptions.Item>
     <Descriptions.Item label="Risk Level">{fraudCase.riskLevel}</Descriptions.Item>
     <Descriptions.Item label="Fraud Type">{fraudCase.fraudType}</Descriptions.Item>
     <Descriptions.Item label="Description">{fraudCase.description}</Descriptions.Item>
     <Descriptions.Item label="Current Status">{fraudCase.status}</Descriptions.Item>
    </Descriptions>
   </Card>

   {decision && (
    <Card style={{ viewTransitionName: 'fraud-decision' }}>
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
       {decision.status === FraudCaseStatus.UNDER_INVESTIGATION
        ? 'Kasus sedang diselidiki'
        : decision.status === FraudCaseStatus.RESOLVED
         ? 'Penipuan terkonfirmasi dan diselesaikan'
         : decision.status === FraudCaseStatus.FALSE_POSITIVE
          ? 'Ditandai sebagai positif palsu'
          : 'Kasus ditutup'}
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
       onClick={() => router.push('/backoffice/fraud')}
      >
       Kembali ke daftar
      </Button>
     </div>
    </Card>
   )}

   {!decision && (fraudCase.status === FraudCaseStatus.OPEN || fraudCase.status === FraudCaseStatus.UNDER_INVESTIGATION) && (
    <Card
     style={{ viewTransitionName: 'fraud-decision' }}
     title={<Typography.Title level={4} style={{ margin: 0 }}>Resolve Case</Typography.Title>}
    >
     <Space orientation="vertical" size={16} style={{ width: '100%' }}>
      <Space orientation="vertical" size={4} style={{ width: '100%' }}>
       <Typography.Text strong>Notes</Typography.Text>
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
        onClick={() => mutation.mutate(FraudCaseStatus.UNDER_INVESTIGATION)}
        loading={mutation.isPending && mutation.variables === FraudCaseStatus.UNDER_INVESTIGATION}
        disabled={mutation.isPending}
       >
        Investigate
       </Button>
       <Button
        type="primary"
        onClick={() => mutation.mutate(FraudCaseStatus.RESOLVED)}
        loading={mutation.isPending && mutation.variables === FraudCaseStatus.RESOLVED}
        disabled={mutation.isPending}
       >
        Resolve (Confirmed Fraud)
       </Button>
       <Button
        onClick={() => mutation.mutate(FraudCaseStatus.FALSE_POSITIVE)}
        loading={mutation.isPending && mutation.variables === FraudCaseStatus.FALSE_POSITIVE}
        disabled={mutation.isPending}
       >
        False Positive
       </Button>
       <Button
        onClick={() => mutation.mutate(FraudCaseStatus.CLOSED)}
        loading={mutation.isPending && mutation.variables === FraudCaseStatus.CLOSED}
        disabled={mutation.isPending}
       >
        Close
       </Button>
      </Flex>
     </Space>
    </Card>
   )}
  </Space>
 );
}
