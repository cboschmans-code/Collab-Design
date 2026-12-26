import type { ApiClients, CanvasVersion } from "@collab/api-client";
import { replaceContent } from "@collab/canvas-model";
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import * as Y from "yjs";
import { unwrap, useApi } from "@/shared/api";
import { useEditor } from "./context";
import type { CanvasSession } from "./session/CanvasSession";
import { stateBytes } from "./session/stateBytes";

const PAGE = 30;
export const BEFORE_RESTORE = "Before restore";

const keys = {
  list: (id: string) => ["canvas-versions", id] as const,
  state: (id: string, version: number) => ["canvas-version", id, version] as const,
};

const listVersions = (api: ApiClients, id: string, limit: number, cursor?: string) =>
  unwrap(
    api.canvas.GET("/api/v1/documents/{id}/versions", {
      params: { path: { id }, query: { limit, ...(cursor && { cursor }) } },
    }),
  );

const nameNewest = (api: ApiClients, id: string, name: string) =>
  unwrap(
    api.canvas.POST("/api/v1/documents/{id}/versions", {
      params: { path: { id } },
      body: { name },
    }),
  );

/** Stores what is on the screen now, and returns the version that it became. */
async function storeNow(api: ApiClients, session: CanvasSession): Promise<CanvasVersion> {
  await session.transport.flush();
  const [newest] = (await listVersions(api, session.documentId, 1)).items;
  if (!newest) throw new Error("There is no version");
  return newest;
}

export function useVersions() {
  const api = useApi();
  const { documentId } = useEditor().session;
  return useInfiniteQuery({
    queryKey: keys.list(documentId),
    queryFn: ({ pageParam }) => listVersions(api, documentId, PAGE, pageParam),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (page) => page.nextCursor ?? undefined,
    staleTime: 0,
  });
}

export function useVersionState(version: number) {
  const api = useApi();
  const { documentId: id } = useEditor().session;
  return useQuery({
    queryKey: keys.state(id, version),
    queryFn: () =>
      stateBytes(
        api.canvas.GET("/api/v1/documents/{id}/versions/{version}/state", {
          params: { path: { id, version } },
          parseAs: "arrayBuffer",
        }),
      ),
    // It never changes, but it can be many megabytes.
    staleTime: Infinity,
    gcTime: 60_000,
  });
}

/**
 * Gives the canvas as it is now a name. When nothing changed since a version that has a name
 * already, it returns that name, and only takes its place when `rename` says so.
 */
export function useNameVersion() {
  const api = useApi();
  const queryClient = useQueryClient();
  const { session } = useEditor();
  const { documentId } = session;
  return useMutation({
    mutationFn: async ({ name, rename }: { name: string; rename: boolean }) => {
      const newest = await storeNow(api, session);
      if (newest.name && newest.name !== name && !rename) return { alreadyNamed: newest.name };
      await nameNewest(api, documentId, name);
      return { alreadyNamed: null };
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: keys.list(documentId) }),
  });
}

/** Makes the canvas like an older version, for everyone. An edit like any other, so it can be undone. */
export function useRestore() {
  const api = useApi();
  const queryClient = useQueryClient();
  const { session } = useEditor();
  const { documentId } = session;
  return useMutation({
    mutationFn: async (state: Uint8Array) => {
      const newest = await storeNow(api, session);
      // Versions without a name are thrown away in time. One with a name keeps the name it has.
      if (!newest.name) await nameNewest(api, documentId, BEFORE_RESTORE);
      const old = new Y.Doc();
      Y.applyUpdate(old, state);
      const done = session.edit((doc) => {
        replaceContent(doc, old);
        return true;
      });
      old.destroy();
      if (!done) throw new Error("The canvas cannot be changed now");
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: keys.list(documentId) }),
  });
}
