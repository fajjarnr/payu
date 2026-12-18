'use client';

import { useQuery, useMutation, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { MutationPresets } from '@/lib/mutation-config';
import WalletService from '@/services/WalletService';
import type { CreateCardRequest, VirtualCard } from '@/services/WalletService';

async function patchCardStatus(
  qc: QueryClient,
  cardId: string,
  status: VirtualCard['status'],
) {
  await qc.cancelQueries({ queryKey: ['cards'] });
  const snapshots = qc.getQueriesData<VirtualCard[]>({ queryKey: ['cards'] });
  qc.setQueriesData<VirtualCard[]>({ queryKey: ['cards'] }, (old) =>
    old?.map((card) => (card.id === cardId ? { ...card, status } : card)),
  );
  return snapshots;
}

export function useCards(accountId?: string) {
  return useQuery({
    queryKey: ['cards', accountId],
    queryFn: () => WalletService.listCards(accountId!),
    enabled: !!accountId,
    staleTime: 2 * 60 * 1000,
    gcTime: 10 * 60 * 1000,
  });
}

export function useCard(cardId: string) {
  return useQuery({
    queryKey: ['card', cardId],
    queryFn: () => WalletService.getCard(cardId),
    enabled: !!cardId,
    staleTime: 2 * 60 * 1000,
    gcTime: 10 * 60 * 1000,
  });
}

export function useCreateCard() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (request: CreateCardRequest) => WalletService.createCard(request),
    ...MutationPresets.financial,
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['cards'] }); },
  });
}

export function useFreezeCard() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (cardId: string) => WalletService.freezeCard(cardId),
    ...MutationPresets.nonFinancial,
    onMutate: (cardId) => patchCardStatus(qc, cardId, 'FROZEN'),
    onError: (_error, _cardId, snapshots) => {
      snapshots?.forEach(([key, data]) => qc.setQueryData(key, data));
    },
    onSettled: () => { qc.invalidateQueries({ queryKey: ['cards'] }); },
  });
}

export function useUnfreezeCard() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (cardId: string) => WalletService.unfreezeCard(cardId),
    ...MutationPresets.nonFinancial,
    onMutate: (cardId) => patchCardStatus(qc, cardId, 'ACTIVE'),
    onError: (_error, _cardId, snapshots) => {
      snapshots?.forEach(([key, data]) => qc.setQueryData(key, data));
    },
    onSettled: () => { qc.invalidateQueries({ queryKey: ['cards'] }); },
  });
}

export function useDeleteCard() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (cardId: string) => WalletService.deleteCard(cardId),
    ...MutationPresets.nonFinancial,
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['cards'] }); },
  });
}

export function useUpdateCard() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ cardId, data }: { cardId: string; data: import('@/services/WalletService').UpdateCardRequest }) =>
      WalletService.updateCard(cardId, data),
    ...MutationPresets.nonFinancial,
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['cards'] }); },
  });
}
