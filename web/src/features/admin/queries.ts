import type { Workspace, WorkspaceRole } from "@collab/api-client";
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import { workspaceDeleted, workspacesKeys } from "@/features/workspaces";
import { unwrap, useApi } from "@/shared/api";
import { toast } from "@/shared/ui";
import { rememberUsers } from "@/shared/users";

const PAGE = 50;
const nextPage = (page: { nextCursor?: string | null }) => page.nextCursor ?? undefined;
const FIRST = undefined as string | undefined;

const keys = {
  members: (id: string) => ["admin", id, "members"] as const,
  invitations: (id: string) => ["admin", id, "invitations"] as const,
  canvas: (id: string) => ["admin", id, "canvas"] as const,
  audit: (id: string) => ["admin", id, "audit"] as const,
};

export function useAllMembers(id: string, query: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useInfiniteQuery({
    queryKey: [...keys.members(id), query],
    queryFn: async ({ pageParam }) => {
      const page = await unwrap(
        api.auth.GET("/api/v1/workspaces/{id}/members", {
          params: {
            path: { id },
            query: {
              limit: PAGE,
              ...(query && { query }),
              ...(pageParam && { cursor: pageParam }),
            },
          },
        }),
      );
      rememberUsers(
        queryClient,
        page.items.map((it) => it.user),
      );
      return page;
    },
    initialPageParam: FIRST,
    getNextPageParam: nextPage,
    staleTime: 0,
    placeholderData: (previous) => previous,
  });
}

/** After a change of members: who may be mentioned or invited, and maybe the user's own role. */
function useMembersChanged(id: string) {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: keys.members(id) }),
      queryClient.invalidateQueries({ queryKey: ["workspace-members", id] }),
      queryClient.invalidateQueries({ queryKey: workspacesKeys.all }),
    ]);
}

export function useChangeRole(id: string) {
  const api = useApi();
  const changed = useMembersChanged(id);
  return useMutation({
    mutationFn: ({ userId, role }: { userId: string; role: WorkspaceRole }) =>
      unwrap(
        api.auth.PATCH("/api/v1/workspaces/{id}/members/{userId}", {
          params: { path: { id, userId } },
          body: { role },
        }),
      ),
    onSuccess: changed,
  });
}

export function useRemoveMember(id: string) {
  const api = useApi();
  const changed = useMembersChanged(id);
  return useMutation({
    mutationFn: (userId: string) =>
      unwrap(
        api.auth.DELETE("/api/v1/workspaces/{id}/members/{userId}", {
          params: { path: { id, userId } },
        }),
      ),
    onSuccess: changed,
  });
}

export function useInvitations(id: string) {
  const api = useApi();
  return useQuery({
    queryKey: keys.invitations(id),
    queryFn: async () =>
      (
        await unwrap(
          api.auth.GET("/api/v1/workspaces/{id}/invitations", { params: { path: { id } } }),
        )
      ).items,
    staleTime: 0,
  });
}

export function useRevokeInvitation(id: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (invitationId: string) =>
      unwrap(
        api.auth.DELETE("/api/v1/workspaces/{id}/invitations/{invitationId}", {
          params: { path: { id, invitationId } },
        }),
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: keys.invitations(id) }),
  });
}

/** Asks again for what an invitation changes. */
export function useInvited(id: string) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: keys.invitations(id) });
    void queryClient.invalidateQueries({ queryKey: keys.members(id) });
  };
}

function useChangedWorkspace() {
  const queryClient = useQueryClient();
  return (id: string, values: Partial<Workspace>) =>
    queryClient.setQueryData<Workspace[]>(workspacesKeys.all, (all) =>
      all?.map((it) => (it.id === id ? { ...it, ...values } : it)),
    );
}

export function useRenameWorkspace(id: string) {
  const api = useApi();
  const changed = useChangedWorkspace();
  return useMutation({
    mutationFn: (name: string) =>
      unwrap(
        api.auth.PATCH("/api/v1/workspaces/{id}", { params: { path: { id } }, body: { name } }),
      ),
    onSuccess: (_, name) => changed(id, { name }),
  });
}

export function useDeleteWorkspace({ id, name }: Workspace) {
  const api = useApi();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  return useMutation({
    mutationFn: () =>
      unwrap(api.auth.DELETE("/api/v1/workspaces/{id}", { params: { path: { id } } })),
    // Here and not in the dialog, which is gone when the live event is first.
    onSuccess: async () => {
      await navigate("/?choose");
      workspaceDeleted(queryClient, id);
      toast(`${name} was deleted`);
    },
  });
}

export function useSetLegalHold(id: string) {
  const api = useApi();
  const changed = useChangedWorkspace();
  return useMutation({
    mutationFn: (body: { enabled: boolean; reason?: string }) =>
      unwrap(
        api.auth.PUT("/api/v1/workspaces/{id}/legal-hold", { params: { path: { id } }, body }),
      ),
    onSuccess: (_, { enabled }) => changed(id, { legalHold: enabled }),
  });
}

export function useCanvasSettings(workspaceId: string) {
  const api = useApi();
  return useQuery({
    queryKey: keys.canvas(workspaceId),
    queryFn: () =>
      unwrap(
        api.canvas.GET("/api/v1/workspaces/{workspaceId}/canvas-settings", {
          params: { path: { workspaceId } },
        }),
      ),
    staleTime: 0,
  });
}

export function useSetCanvasSettings(workspaceId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: { collaborationEnabled: boolean }) =>
      unwrap(
        api.canvas.PUT("/api/v1/workspaces/{workspaceId}/canvas-settings", {
          params: { path: { workspaceId } },
          body,
        }),
      ),
    onSuccess: (_, body) => queryClient.setQueryData(keys.canvas(workspaceId), body),
  });
}

export function useAuditLog(id: string, action: string) {
  const api = useApi();
  return useInfiniteQuery({
    queryKey: [...keys.audit(id), action],
    queryFn: ({ pageParam }) =>
      unwrap(
        api.auth.GET("/api/v1/workspaces/{id}/audit", {
          params: {
            path: { id },
            query: {
              limit: PAGE,
              ...(action && { action }),
              ...(pageParam && { cursor: pageParam }),
            },
          },
        }),
      ),
    initialPageParam: FIRST,
    getNextPageParam: nextPage,
    staleTime: 0,
  });
}
