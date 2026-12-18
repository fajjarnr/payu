'use client';

import { useQuery, useMutation, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { MutationPresets } from '@/lib/mutation-config';
import TransactionService from '@/services/TransactionService';
import type { CreateScheduledTransferRequest, ScheduledTransfer } from '@/services/TransactionService';

async function patchScheduledStatus(
  qc: QueryClient,
  id: string,
  status: ScheduledTransfer['status'],
) {
  await qc.cancelQueries({ queryKey: ['scheduled-transfers'] });
  const snapshots = qc.getQueriesData<ScheduledTransfer[]>({
    queryKey: ['scheduled-transfers'],
  });
  qc.setQueriesData<ScheduledTransfer[]>(
    { queryKey: ['scheduled-transfers'] },
    (old) =>
      Array.isArray(old)
        ? old.map((transfer) =>
            transfer.id === id ? { ...transfer, status } : transfer,
          )
        : old,
  );
  return snapshots;
}

export function useScheduledTransfers(accountId: string) {
  return useQuery({
    queryKey: ['scheduled-transfers', accountId],
    queryFn: () => TransactionService.getAccountScheduledTransfers(accountId),
    enabled: !!accountId,
    staleTime: 2 * 60 * 1000,
    gcTime: 10 * 60 * 1000,
  });
}

export function useScheduledTransfer(id: string) {
  return useQuery({
    queryKey: ['scheduled-transfer', id],
    queryFn: () => TransactionService.getScheduledTransfer(id),
    enabled: !!id,
  });
}

export function useCreateScheduledTransfer() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (request: CreateScheduledTransferRequest) =>
      TransactionService.createScheduledTransfer(request),
    // BUG-FE-021: Use financial preset for scheduled transfer creation (sets up money movement)
    ...MutationPresets.financial,
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['scheduled-transfers'] }); },
  });
}

export function useUpdateScheduledTransfer() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: Partial<CreateScheduledTransferRequest> }) =>
      TransactionService.updateScheduledTransfer(id, data),
    ...MutationPresets.nonFinancial,
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: ['scheduled-transfer', vars.id] });
      qc.invalidateQueries({ queryKey: ['scheduled-transfers'] });
    },
  });
}

export function useCancelScheduledTransfer() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => TransactionService.cancelScheduledTransfer(id),
    ...MutationPresets.nonFinancial,
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['scheduled-transfers'] }); },
  });
}

export function usePauseScheduledTransfer() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => TransactionService.pauseScheduledTransfer(id),
    ...MutationPresets.nonFinancial,
    onMutate: (id) => patchScheduledStatus(qc, id, 'PAUSED'),
    onError: (_error, _id, snapshots) => {
      snapshots?.forEach(([key, data]) => qc.setQueryData(key, data));
    },
    onSettled: () => { qc.invalidateQueries({ queryKey: ['scheduled-transfers'] }); },
  });
}

export function useResumeScheduledTransfer() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => TransactionService.resumeScheduledTransfer(id),
    ...MutationPresets.nonFinancial,
    onMutate: (id) => patchScheduledStatus(qc, id, 'ACTIVE'),
    onError: (_error, _id, snapshots) => {
      snapshots?.forEach(([key, data]) => qc.setQueryData(key, data));
    },
    onSettled: () => { qc.invalidateQueries({ queryKey: ['scheduled-transfers'] }); },
  });
}
