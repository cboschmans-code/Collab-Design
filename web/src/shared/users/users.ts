import type { ApiClients, User } from "@collab/api-client";
import { type QueryClient, queryOptions, useQueries, useQuery } from "@tanstack/react-query";
import { unwrap, useApi } from "../api";

export const usersKeys = { byId: (id: string) => ["users", id] as const };

const WAIT_MS = 20;
const MAX_IDS = 200;

type Load = (id: string) => Promise<User | null>;
const loaders = new WeakMap<ApiClients, Load>();

/** Collects the ids that are asked for at about the same time into one request. */
export function userLoader(api: ApiClients): Load {
  const existing = loaders.get(api);
  if (existing) return existing;
  let waiting = new Map<string, PromiseWithResolvers<User | null>>();

  async function send(batch: typeof waiting) {
    try {
      const { items } = await unwrap(
        api.auth.GET("/api/v1/users", { params: { query: { ids: [...batch.keys()] } } }),
      );
      const found = new Map(items.map((it) => [it.id, it]));
      for (const [id, { resolve }] of batch) resolve(found.get(id) ?? null);
    } catch (error) {
      for (const { reject } of batch.values()) reject(error);
    }
  }

  function flush() {
    const batch = waiting;
    waiting = new Map();
    if (batch.size > 0) void send(batch);
  }

  const load: Load = (id) => {
    let entry = waiting.get(id);
    if (!entry) {
      entry = Promise.withResolvers<User | null>();
      waiting.set(id, entry);
      if (waiting.size === 1) setTimeout(flush, WAIT_MS);
      if (waiting.size === MAX_IDS) flush();
    }
    return entry.promise;
  };
  loaders.set(api, load);
  return load;
}

function userQuery(api: ApiClients, id: string) {
  return queryOptions({
    queryKey: usersKeys.byId(id),
    queryFn: () => userLoader(api)(id),
    staleTime: 10 * 60_000,
  });
}

export const UNKNOWN_NAME = "Someone";

export function useUserName(id: string): string {
  return useQuery(userQuery(useApi(), id)).data?.displayName ?? UNKNOWN_NAME;
}

/** The names of these people, in the same order. */
export function useUserNames(ids: string[]): string[] {
  const api = useApi();
  return useQueries({
    queries: ids.map((id) => userQuery(api, id)),
    combine: (results) => results.map((it) => it.data?.displayName ?? UNKNOWN_NAME),
  });
}

/** Saves a request for people that came along with something else. */
export function rememberUsers(queryClient: QueryClient, users: User[]) {
  for (const it of users) queryClient.setQueryData(usersKeys.byId(it.id), it);
}

/** The name of someone who is on the screen already. */
export function knownUserName(queryClient: QueryClient, id: string): string | undefined {
  return queryClient.getQueryData<User | null>(usersKeys.byId(id))?.displayName;
}
