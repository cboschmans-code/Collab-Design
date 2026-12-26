import type { NewCanvasExport } from "@collab/api-client";
import { useMutation, useQuery } from "@tanstack/react-query";
import { unwrap, useApi } from "@/shared/api";
import { useEditor } from "./context";

const OFTEN_MS = 2_000;
const SELDOM_MS = 10_000;
const OFTEN = 30;

export function useRequestExport() {
  const api = useApi();
  const { session } = useEditor();
  return useMutation({
    mutationFn: async (body: NewCanvasExport) => {
      // The server makes it from the latest version that it has.
      await session.transport.flush();
      const { exportId } = await unwrap(
        api.canvas.POST("/api/v1/documents/{id}/exports", {
          params: { path: { id: session.documentId } },
          body,
        }),
      );
      return exportId;
    },
  });
}

/** Asks how far an export is, until it is done. */
export function useExport(exportId: string | null) {
  const api = useApi();
  return useQuery({
    queryKey: ["canvas-export", exportId],
    queryFn: () =>
      unwrap(
        api.canvas.GET("/api/v1/exports/{exportId}", {
          params: { path: { exportId: exportId ?? "" } },
        }),
      ),
    enabled: exportId !== null,
    refetchInterval: ({ state }) => {
      if (state.data && state.data.status !== "REQUESTED") return false;
      return state.dataUpdateCount < OFTEN ? OFTEN_MS : SELDOM_MS;
    },
  });
}
