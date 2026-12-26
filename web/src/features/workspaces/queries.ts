import type { Member, Workspace, WorkspaceRole } from "@collab/api-client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useParams } from "react-router";
import { unwrap, useApi } from "@/shared/api";
import { useSession } from "@/shared/auth";
import { rememberUsers } from "@/shared/users";

export const workspacesKeys = {
  all: ["workspaces"] as const,
  members: (id: string, query: string) => ["workspace-members", id, query] as const,
};

export function useWorkspaces() {
  const api = useApi();
  return useQuery({
    queryKey: workspacesKeys.all,
    queryFn: async () => (await unwrap(api.auth.GET("/api/v1/workspaces"))).items,
  });
}

/** The workspace of the current address. Undefined while loading, null when there is none. */
export function useCurrentWorkspace(): Workspace | null | undefined {
  const { slug } = useParams();
  const { data } = useWorkspaces();
  return data && (data.find((it) => it.slug === slug) ?? null);
}

export function useCreateWorkspace() {
  const api = useApi();
  const session = useSession();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: { name: string; slug: string }) =>
      unwrap(api.auth.POST("/api/v1/workspaces", { body })),
    onSuccess: async (created) => {
      queryClient.setQueryData<Workspace[]>(workspacesKeys.all, (all) => [...(all ?? []), created]);
      // The token names the workspaces of its owner.
      await session.refresh().catch(() => undefined);
    },
  });
}

/** The first people whose name or email matches. */
export function useMembers(workspaceId: string, query: string, enabled = true) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useQuery({
    queryKey: workspacesKeys.members(workspaceId, query),
    queryFn: async (): Promise<Member[]> => {
      const { items } = await unwrap(
        api.auth.GET("/api/v1/workspaces/{id}/members", {
          params: { path: { id: workspaceId }, query: { limit: 20, ...(query && { query }) } },
        }),
      );
      rememberUsers(
        queryClient,
        items.map((it) => it.user),
      );
      return items;
    },
    enabled,
    placeholderData: (previous) => previous,
  });
}

export function useInvite(workspaceId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: { emails: string[]; role: WorkspaceRole }) =>
      unwrap(
        api.auth.POST("/api/v1/workspaces/{id}/invitations", {
          params: { path: { id: workspaceId } },
          body,
        }),
      ),
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: ["workspace-members", workspaceId] }),
  });
}
