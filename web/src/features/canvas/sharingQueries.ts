import type { CanvasGrant, CanvasRole } from "@collab/api-client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { unwrap, useApi } from "@/shared/api";
import { loadCanvas } from "./queries";

const keys = {
  document: (id: string) => ["canvas", id] as const,
  grants: (id: string) => ["canvas", id, "grants"] as const,
};

export type GrantSubject = Pick<CanvasGrant, "subjectType" | "subjectId">;
export const isSame = (a: GrantSubject, b: GrantSubject) =>
  a.subjectType === b.subjectType && a.subjectId === b.subjectId;

/** Who owns it, and what we may do, as it is now. */
export function useCanvasDocument(id: string) {
  const api = useApi();
  return useQuery({
    queryKey: keys.document(id),
    queryFn: () => loadCanvas(api, id),
    staleTime: 0,
  });
}

function useLoadGrants(id: string) {
  const api = useApi();
  return async () =>
    (await unwrap(api.canvas.GET("/api/v1/documents/{id}/grants", { params: { path: { id } } })))
      .items;
}

export function useGrants(id: string) {
  const load = useLoadGrants(id);
  return useQuery({ queryKey: keys.grants(id), queryFn: load, staleTime: 0 });
}

/** Gives some people or channels a role, or takes their access away with null. */
export function useShare(id: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  const load = useLoadGrants(id);
  return useMutation({
    mutationFn: async ({
      subjects,
      role,
    }: {
      subjects: GrantSubject[];
      role: CanvasRole | null;
    }) => {
      // The server takes the whole list, so start from what others made of it in the meantime.
      const others = (await load()).filter((it) => !subjects.some((one) => isSame(one, it)));
      const items = [...others, ...(role ? subjects.map((it) => ({ ...it, role })) : [])].map(
        ({ subjectType, subjectId, role: its }) => ({ subjectType, subjectId, role: its }),
      );
      await unwrap(
        api.canvas.PUT("/api/v1/documents/{id}/grants", {
          params: { path: { id } },
          body: { items },
        }),
      );
    },
    scope: { id: `share ${id}` }, // one after the other
    onSettled: () => queryClient.invalidateQueries({ queryKey: keys.document(id) }),
  });
}

export function useTransferOwnership(id: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (userId: string) =>
      unwrap(
        api.canvas.POST("/api/v1/documents/{id}/transfer-ownership", {
          params: { path: { id } },
          body: { userId },
        }),
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: keys.document(id) }),
  });
}
