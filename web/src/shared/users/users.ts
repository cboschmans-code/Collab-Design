import type { ApiClients, User } from "@collab/api-client";
import { type QueryClient, queryOptions, useQueries, useQuery } from "@tanstack/react-query";
import { unwrap, useApi } from "../api";
import { batchLoader } from "../lib";

export const usersKeys = { byId: (id: string) => ["users", id] as const };

const MAX_IDS = 200;

type Load = (id: string) => Promise<User | null>;
const loaders = new WeakMap<ApiClients, Load>();

export function userLoader(api: ApiClients): Load {
  let load = loaders.get(api);
  if (!load) {
    load = batchLoader(async (ids) => {
      const { items } = await unwrap(api.auth.GET("/api/v1/users", { params: { query: { ids } } }));
      return new Map(items.map((it) => [it.id, it]));
    }, MAX_IDS);
    loaders.set(api, load);
  }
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

/** Undefined while loading, null for someone we may not see. */
export function useUser(id: string): User | null | undefined {
  return useQuery(userQuery(useApi(), id)).data;
}

export function useUserName(id: string): string {
  return useUser(id)?.displayName ?? UNKNOWN_NAME;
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
