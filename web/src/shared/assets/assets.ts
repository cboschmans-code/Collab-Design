import type { ApiClients, Asset } from "@collab/api-client";
import { useQueries, useQuery } from "@tanstack/react-query";
import { unwrap, useApi } from "../api";
import { batchLoader } from "../lib";

export const assetsKeys = {
  byId: (id: string) => ["assets", id] as const,
  thumbnail: (id: string, size: number) => ["asset-thumbnail", id, size] as const,
};

const MAX_IDS = 100;

type Load = (id: string) => Promise<Asset | null>;
const loaders = new WeakMap<ApiClients, Load>();

function assetLoader(api: ApiClients): Load {
  let load = loaders.get(api);
  if (!load) {
    load = batchLoader(async (ids) => {
      const { items } = await unwrap(
        api.assets.GET("/api/v1/assets", { params: { query: { ids } } }),
      );
      return new Map(items.map((it) => [it.id, it]));
    }, MAX_IDS);
    loaders.set(api, load);
  }
  return load;
}

/** Files in the same order. Undefined while loading, null for one that is gone. */
export function useAssets(ids: string[]): (Asset | null | undefined)[] {
  const api = useApi();
  return useQueries({
    queries: ids.map((id) => ({
      queryKey: assetsKeys.byId(id),
      queryFn: () => assetLoader(api)(id),
      staleTime: 10 * 60_000,
    })),
    combine: (results) => results.map((it) => (it.data?.status === "DELETED" ? null : it.data)),
  });
}

const RENEW_BEFORE_MS = 5 * 60_000;

/** An address for an `img`. It works for an hour, so a new one is fetched before that. */
export function useThumbnail(id: string | null | undefined, size: 256 | 1024) {
  const api = useApi();
  return useQuery({
    queryKey: assetsKeys.thumbnail(id ?? "", size),
    queryFn: () =>
      unwrap(
        api.assets.GET("/api/v1/assets/{id}/thumbnail", {
          params: { path: { id: id ?? "" }, query: { size, redirect: false } },
        }),
      ),
    enabled: !!id,
    staleTime: ({ state: { data } }) =>
      data ? Math.max(Date.parse(data.expiresAt) - RENEW_BEFORE_MS - Date.now(), 0) : 0,
    gcTime: 60 * 60_000,
    select: (it) => it.url,
  });
}

/** Storage sends the file as an attachment, so the page stays where it is. */
export async function downloadAsset(api: ApiClients, id: string): Promise<void> {
  const { url } = await unwrap(
    api.assets.GET("/api/v1/assets/{id}/download", {
      params: { path: { id }, query: { redirect: false } },
    }),
  );
  const link = document.createElement("a");
  link.href = url;
  link.download = "";
  link.click();
}
