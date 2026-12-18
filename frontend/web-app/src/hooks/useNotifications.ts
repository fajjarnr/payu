'use client';

import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { MutationPresets } from '@/lib/mutation-config';
import NotificationService from '@/services/NotificationService';

export function useNotifications(userId: string, size = 20) {
  return useQuery({
    queryKey: ['notifications', userId, size],
    queryFn: () => NotificationService.getUserNotifications(userId, size),
    enabled: !!userId,
    staleTime: 30 * 1000,
    gcTime: 5 * 60 * 1000,
  });
}

export function useNotification(id: string) {
  return useQuery({
    queryKey: ['notification', id],
    queryFn: () => NotificationService.getNotification(id),
    enabled: !!id,
    staleTime: 30 * 1000,
    gcTime: 5 * 60 * 1000,
  });
}

type NotificationRow = { id: string; readAt?: string | null } & Record<string, unknown>;

export function useMarkNotificationRead() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (notificationId: string) => NotificationService.markAsRead(notificationId),
    ...MutationPresets.nonFinancial,
    onMutate: async (notificationId) => {
      await qc.cancelQueries({ queryKey: ['notifications'] });
      const snapshots = qc.getQueriesData<NotificationRow[]>({
        queryKey: ['notifications'],
      });
      qc.setQueriesData<NotificationRow[]>(
        { queryKey: ['notifications'] },
        (old) =>
          Array.isArray(old)
            ? old.map((notification) =>
                notification.id === notificationId
                  ? {
                      ...notification,
                      readAt: notification.readAt ?? new Date().toISOString(),
                    }
                  : notification,
              )
            : old,
      );
      return snapshots;
    },
    onError: (_error, _id, snapshots) => {
      snapshots?.forEach(([key, data]) => qc.setQueryData(key, data));
    },
    onSettled: () => { qc.invalidateQueries({ queryKey: ['notifications'] }); },
  });
}
