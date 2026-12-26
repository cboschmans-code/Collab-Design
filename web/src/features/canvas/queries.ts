import type { ApiClients, CanvasDocument } from "@collab/api-client";
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { unwrap, useApi } from "@/shared/api";

const PAGE = 30;

const keys = {
  lists: (workspaceId: string) => ["canvases", workspaceId] as const,
  thumbnail: (id: string, editedAt: string) => ["canvas-thumbnail", id, editedAt] as const,
};

export function useCanvases(workspaceId: string, query: string, ownedByMe: boolean) {
  const api = useApi();
  return useInfiniteQuery({
    queryKey: [...keys.lists(workspaceId), query, ownedByMe],
    queryFn: ({ pageParam }) =>
      unwrap(
        api.canvas.GET("/api/v1/workspaces/{workspaceId}/documents", {
          params: {
            path: { workspaceId },
            query: {
              limit: PAGE,
              ownedByMe,
              ...(query && { query }),
              ...(pageParam && { cursor: pageParam }),
            },
          },
        }),
      ),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (page) => page.nextCursor ?? undefined,
    // Others change this list too, and nothing tells us.
    staleTime: 0,
    placeholderData: (previous) => previous,
  });
}

export function useCanvasThumbnail(id: string, editedAt: string, exists: boolean) {
  const api = useApi();
  return useQuery({
    queryKey: keys.thumbnail(id, editedAt),
    queryFn: () =>
      unwrap(
        api.canvas.GET("/api/v1/documents/{id}/thumbnail", {
          params: { path: { id }, query: { redirect: false } },
        }),
      ),
    enabled: exists,
    // A new one follows up to a minute after the edit, under the same time of editing.
    staleTime: 60_000,
    select: (it) => it.url,
  });
}

export const loadCanvas = (api: ApiClients, id: string): Promise<CanvasDocument> =>
  unwrap(api.canvas.GET("/api/v1/documents/{id}", { params: { path: { id } } }));

export const renameCanvas = (api: ApiClients, id: string, title: string) =>
  unwrap(api.canvas.PATCH("/api/v1/documents/{id}", { params: { path: { id } }, body: { title } }));

/** The changes that one can make from the list. */
export function useCanvasChanges(workspaceId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  const onSuccess = () => queryClient.invalidateQueries({ queryKey: keys.lists(workspaceId) });
  return {
    create: useMutation({
      mutationFn: (title: string) =>
        unwrap(
          api.canvas.POST("/api/v1/workspaces/{workspaceId}/documents", {
            params: { path: { workspaceId } },
            body: { title },
          }),
        ),
      onSuccess,
    }),
    rename: useMutation({
      mutationFn: ({ id, title }: { id: string; title: string }) => renameCanvas(api, id, title),
      onSuccess,
    }),
    duplicate: useMutation({
      mutationFn: (id: string) =>
        unwrap(api.canvas.POST("/api/v1/documents/{id}/duplicate", { params: { path: { id } } })),
      onSuccess,
    }),
    remove: useMutation({
      mutationFn: (id: string) =>
        unwrap(api.canvas.DELETE("/api/v1/documents/{id}", { params: { path: { id } } })),
      onSuccess,
    }),
  };
}
