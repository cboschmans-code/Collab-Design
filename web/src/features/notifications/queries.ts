import type { Notification, NotificationPage, NotificationSettings } from "@collab/api-client";
import {
  type InfiniteData,
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { unwrap, useApi } from "@/shared/api";

export const notificationsKeys = {
  list: ["notifications", "list"] as const,
  settings: ["notifications", "settings"] as const,
};

const PAGE = 30;

type Pages = InfiniteData<NotificationPage, string | undefined>;

export function useNotifications() {
  const api = useApi();
  return useInfiniteQuery({
    queryKey: notificationsKeys.list,
    queryFn: ({ pageParam }) =>
      unwrap(
        api.worker.GET("/api/v1/notifications", {
          params: { query: { limit: PAGE, ...(pageParam && { cursor: pageParam }) } },
        }),
      ),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (page) => page.nextCursor ?? undefined,
    // No event tells what was read on another device: ask when the user comes back.
    staleTime: 0,
  });
}

export function addNotification(queryClient: QueryClient, added: Notification) {
  queryClient.setQueryData<Pages>(notificationsKeys.list, (data) => {
    const [first, ...others] = data?.pages ?? [];
    if (!data || !first) return data;
    if (data.pages.some((page) => page.items.some((it) => it.id === added.id))) return data;
    const unreadCount = first.unreadCount + (added.readAt ? 0 : 1);
    return {
      ...data,
      pages: [{ ...first, items: [added, ...first.items], unreadCount }, ...others],
    };
  });
}

/** @param ids null for all of them */
export function withRead(data: Pages | undefined, ids: string[] | null, now: string) {
  const first = data?.pages[0];
  if (!data || !first) return data;
  let changed = 0;
  const pages = data.pages.map((page) => ({
    ...page,
    items: page.items.map((it) => {
      if (it.readAt || (ids && !ids.includes(it.id))) return it;
      changed++;
      return { ...it, readAt: now };
    }),
  }));
  const unreadCount = ids ? Math.max(first.unreadCount - changed, 0) : 0;
  return { ...data, pages: pages.map((page) => ({ ...page, unreadCount })) };
}

/** Marks these as read, or all with `null`. */
export function useMarkNotificationsRead() {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (ids: string[] | null) =>
      unwrap(
        api.worker.POST("/api/v1/notifications/read", {
          body: ids ? { ids, all: false } : { all: true },
        }),
      ),
    onMutate: (ids) =>
      queryClient.setQueryData<Pages>(notificationsKeys.list, (data) =>
        withRead(data, ids, new Date().toISOString()),
      ),
    onError: () => queryClient.invalidateQueries({ queryKey: notificationsKeys.list }),
  });
}

export function useNotificationSettings() {
  const api = useApi();
  return useQuery({
    queryKey: notificationsKeys.settings,
    queryFn: () => unwrap(api.worker.GET("/api/v1/notifications/settings")),
  });
}

export function useSaveNotificationSettings() {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: NotificationSettings) =>
      unwrap(api.worker.PUT("/api/v1/notifications/settings", { body })),
    onSuccess: (_, saved) => queryClient.setQueryData(notificationsKeys.settings, saved),
  });
}
