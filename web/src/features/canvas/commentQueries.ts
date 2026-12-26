import type { ApiClients, CanvasThread } from "@collab/api-client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { unwrap, useApi } from "@/shared/api";
import { useEditor, useSessionState } from "./context";
import type { CommentPlace } from "./editorState";

const PAGE = 200;
const LOOK_AGAIN_MS = 30_000;

const keys = {
  document: (id: string) => ["canvas-comments", id] as const,
  threads: (id: string, resolved: boolean) => ["canvas-comments", id, resolved] as const,
};

/** All of them, because each has a place on the canvas. */
async function loadThreads(api: ApiClients, id: string, resolved: boolean) {
  const threads: CanvasThread[] = [];
  let cursor: string | null | undefined;
  do {
    const page = await unwrap(
      api.canvas.GET("/api/v1/documents/{id}/comments", {
        params: { path: { id }, query: { resolved, limit: PAGE, ...(cursor && { cursor }) } },
      }),
    );
    threads.push(...page.items);
    cursor = page.nextCursor;
  } while (cursor);
  return threads;
}

export function useThreads(resolved: boolean, enabled = true) {
  const api = useApi();
  const { documentId } = useEditor().session;
  return useQuery({
    queryKey: keys.threads(documentId, resolved),
    queryFn: () => loadThreads(api, documentId, resolved),
    enabled,
  });
}

/** Keeps the comments right for as long as the canvas is open. */
export function useLiveComments(isTogether: boolean) {
  const queryClient = useQueryClient();
  const { documentId } = useEditor().session;
  const version = useSessionState((it) => it.commentsVersion);
  useEffect(() => {
    const refresh = () =>
      void queryClient.invalidateQueries({ queryKey: keys.document(documentId) });
    refresh();
    if (isTogether) return;
    // One at a time there is no line to the server, so nothing tells us.
    const timer = setInterval(refresh, LOOK_AGAIN_MS);
    return () => clearInterval(timer);
  }, [queryClient, documentId, version, isTogether]);
}

export function useCommentChanges() {
  const api = useApi();
  const queryClient = useQueryClient();
  const { documentId: id } = useEditor().session;
  const onSettled = () => queryClient.invalidateQueries({ queryKey: keys.document(id) });
  return {
    start: useMutation({
      mutationFn: ({ place, body }: { place: CommentPlace; body: string }) =>
        unwrap(
          api.canvas.POST("/api/v1/documents/{id}/comments", {
            params: { path: { id } },
            body: { ...place, body },
          }),
        ),
      onSettled,
    }),
    reply: useMutation({
      mutationFn: ({ threadId, body }: { threadId: string; body: string }) =>
        unwrap(
          api.canvas.POST("/api/v1/comments/{threadId}/replies", {
            params: { path: { threadId } },
            body: { body },
          }),
        ),
      onSettled,
    }),
    edit: useMutation({
      mutationFn: (it: { threadId: string; commentId: string; body: string }) =>
        unwrap(
          api.canvas.PATCH("/api/v1/comments/{threadId}/replies/{commentId}", {
            params: { path: { threadId: it.threadId, commentId: it.commentId } },
            body: { body: it.body },
          }),
        ),
      onSettled,
    }),
    remove: useMutation({
      mutationFn: (path: { threadId: string; commentId: string }) =>
        unwrap(
          api.canvas.DELETE("/api/v1/comments/{threadId}/replies/{commentId}", {
            params: { path },
          }),
        ),
      onSettled,
    }),
    resolve: useMutation({
      mutationFn: ({ threadId, resolved }: { threadId: string; resolved: boolean }) =>
        unwrap(
          api.canvas.PATCH("/api/v1/comments/{threadId}", {
            params: { path: { threadId } },
            body: { resolved },
          }),
        ),
      onSettled,
    }),
  };
}
