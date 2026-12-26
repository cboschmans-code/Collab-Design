import type { SearchKind } from "@collab/api-client";
import { keepPreviousData, useInfiniteQuery } from "@tanstack/react-query";
import { unwrap, useApi } from "@/shared/api";

export interface SearchFilters {
  kind?: SearchKind;
  containerId?: string;
  authorId?: string;
  before?: string;
  after?: string;
}

export const MAX_QUERY = 200;

export function useSearch(workspaceId: string, q: string, filters: SearchFilters, limit: number) {
  const api = useApi();
  return useInfiniteQuery({
    queryKey: ["search", workspaceId, q, filters, limit],
    queryFn: ({ pageParam, signal }) =>
      unwrap(
        api.worker.GET("/api/v1/workspaces/{workspaceId}/search", {
          params: {
            path: { workspaceId },
            query: { q, limit, ...filters, ...(pageParam && { cursor: pageParam }) },
          },
          signal,
        }),
      ),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (page) => page.nextCursor ?? undefined,
    enabled: q !== "",
    staleTime: 0,
    // The results change in place while the user types.
    placeholderData: keepPreviousData,
  });
}
