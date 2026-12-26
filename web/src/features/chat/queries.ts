import type { ApiClients, Channel, Message, User } from "@collab/api-client";
import {
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { useCallback, useEffect, useEffectEvent, useState } from "react";
import { errorText, unwrap, useApi } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { type ChatSocket, useSocket } from "@/shared/realtime";
import { toast } from "@/shared/ui";
import {
  addMessage,
  changeMessage,
  findMessage,
  type History,
  type HistoryParam,
  withReaction,
} from "./model/cache";
import { chatKeys } from "./model/keys";
import { forgetChannel, setMuted, setUnread } from "./model/realtime";
import { useChatStore } from "./model/store";

const PAGE = 50;

export function useChannels(workspaceId: string) {
  const api = useApi();
  return useQuery({
    queryKey: chatKeys.channels(workspaceId),
    queryFn: async () =>
      (
        await unwrap(
          api.messaging.GET("/api/v1/workspaces/{workspaceId}/channels", {
            params: { path: { workspaceId } },
          }),
        )
      ).items,
  });
}

export function useJoinableChannels(workspaceId: string) {
  const api = useApi();
  return useQuery({
    queryKey: chatKeys.joinable(workspaceId),
    queryFn: async () =>
      (
        await unwrap(
          api.messaging.GET("/api/v1/workspaces/{workspaceId}/channels", {
            params: { path: { workspaceId }, query: { joined: false } },
          }),
        )
      ).items,
    staleTime: 0,
  });
}

/** One channel. Starts with what the sidebar knows, so switching channels does not wait. */
export function useChannel(channelId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useQuery({
    queryKey: chatKeys.channel(channelId),
    queryFn: () =>
      unwrap(api.messaging.GET("/api/v1/channels/{id}", { params: { path: { id: channelId } } })),
    initialData: () =>
      queryClient
        .getQueriesData<Channel[]>({ queryKey: chatKeys.channelLists })
        .flatMap(([, channels]) => channels ?? [])
        .find((it) => it.id === channelId),
    initialDataUpdatedAt: 0,
  });
}

export function useChannelMembers(channelId: string) {
  const api = useApi();
  return useQuery({
    queryKey: chatKeys.members(channelId),
    queryFn: async () => {
      const members = [];
      let cursor: string | null | undefined;
      do {
        const page = await unwrap(
          api.messaging.GET("/api/v1/channels/{id}/members", {
            params: { path: { id: channelId }, query: { limit: 200, ...(cursor && { cursor }) } },
          }),
        );
        members.push(...page.items);
        cursor = page.nextCursor;
      } while (cursor);
      return members;
    },
  });
}

/** @param around the message to open at, or null for the newest ones */
export function useHistory(channelId: string, around: string | null, enabled = true) {
  const api = useApi();
  return useInfiniteQuery({
    queryKey: chatKeys.messages(channelId, around),
    queryFn: ({ pageParam }) => fetchHistory(api, channelId, pageParam),
    enabled,
    staleTime: 0, // no live events while the channel is not on the screen
    initialPageParam: (around ? { around } : {}) as HistoryParam,
    getNextPageParam: (page): HistoryParam | undefined => {
      const oldest = page.items.at(-1);
      return page.hasOlder && oldest ? { before: oldest.id } : undefined;
    },
    getPreviousPageParam: (page): HistoryParam | undefined => {
      const newest = page.items[0];
      return page.hasNewer && newest ? { after: newest.id } : undefined;
    },
  });
}

function fetchHistory(api: ApiClients, channelId: string, param: HistoryParam) {
  return unwrap(
    api.messaging.GET("/api/v1/channels/{id}/messages", {
      params: { path: { id: channelId }, query: { limit: PAGE, ...param } },
    }),
  );
}

/** The first message of the thread that a reply is in. Null for a message that is not a reply. */
export function useThreadOf(messageId: string | null): string | null {
  const api = useApi();
  const { data } = useQuery({
    queryKey: ["chat", "thread-of", messageId],
    queryFn: async () => {
      const found = await unwrap(
        api.messaging.GET("/api/v1/messages/{id}", { params: { path: { id: messageId ?? "" } } }),
      );
      return found.threadRootId ?? null;
    },
    enabled: !!messageId,
  });
  return data ?? null;
}

/** All replies, oldest first. The pages load by themselves, one after the other. */
export function useReplies(rootId: string) {
  const api = useApi();
  const query = useInfiniteQuery({
    queryKey: chatKeys.replies(rootId),
    queryFn: ({ pageParam }) =>
      unwrap(
        api.messaging.GET("/api/v1/messages/{id}/replies", {
          params: {
            path: { id: rootId },
            query: { limit: 200, ...(pageParam && { cursor: pageParam }) },
          },
        }),
      ),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (page) => page.nextCursor ?? undefined,
    staleTime: 0,
  });
  const { hasNextPage, isFetching, isError, fetchNextPage } = query;
  useEffect(() => {
    if (hasNextPage && !isFetching && !isError) void fetchNextPage();
  }, [hasNextPage, isFetching, isError, fetchNextPage]);
  return query;
}

const CATCH_UP_MS = 1_000;

/**
 * Listens to a channel while it is on the screen. Shortly afterwards we ask what came after the
 * newest message we have.
 */
export function useLiveChannel(channelId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  const topic = `/topic/channels/${channelId}`;
  useTopic(topic, chatKeys.channel(channelId));
  useCatchUp(topic, () => catchUp(api, queryClient, channelId));
}

/**
 * The server does not say when a subscription starts, so an event can fall between what we fetched
 * and the first one that we hear of. Fetches again, a moment after each time we start to listen.
 */
function useCatchUp(topic: string, fetchMissed: () => Promise<unknown>) {
  const socket = useSocket();
  const run = useEffectEvent(() => {
    fetchMissed().catch(() => undefined);
  });
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>;
    const soon = () => {
      clearTimeout(timer);
      timer = setTimeout(() => run(), CATCH_UP_MS);
    };
    soon();
    const stop = [
      socket.on("reconnected", soon),
      socket.on("event", ({ type }) => type === "resync" && soon()),
    ];
    return () => {
      clearTimeout(timer);
      for (const it of stop) it();
    };
  }, [socket, topic]);
}

/**
 * Listens to a topic. When the server refused one, without saying which, all of them stopped. Then
 * the query says whether we may still see this, before we listen again.
 */
function useTopic(destination: string, proof: readonly string[]) {
  const socket = useSocket();
  const queryClient = useQueryClient();
  const [refusals, setRefusals] = useState(0);
  const check = useEffectEvent(() => {
    queryClient.refetchQueries({ queryKey: proof, exact: true }, { throwOnError: true }).then(
      () => setRefusals((it) => it + 1),
      () => undefined,
    );
  });
  useEffect(() => socket.watch(destination), [socket, destination, refusals]);
  useEffect(() => socket.on("refused", () => check()), [socket]);
}

async function catchUp(api: ApiClients, queryClient: QueryClient, channelId: string) {
  const history = queryClient.getQueryData<History>(chatKeys.messages(channelId, null));
  if (!history) return;
  const newest = history.pages[0]?.items[0];
  const page = await fetchHistory(api, channelId, newest ? { after: newest.id } : {});
  if (page.hasNewer) {
    await queryClient.invalidateQueries({ queryKey: chatKeys.messages(channelId, null) });
  } else {
    for (const message of page.items.toReversed()) addMessage(queryClient, message);
  }
}

export function useMarkRead(channelId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useCallback(
    async (messageId: string) => {
      await unwrap(
        api.messaging.PUT("/api/v1/channels/{id}/read", {
          params: { path: { id: channelId } },
          body: { lastReadMessageId: messageId },
        }),
      );
      setUnread(queryClient, channelId, () => ({ unreadCount: 0, mentionCount: 0 }));
    },
    [api, queryClient, channelId],
  );
}

export function useReact() {
  const api = useApi();
  const queryClient = useQueryClient();
  const me = useMe();
  return useMutation({
    mutationFn: ({ message, emoji, add }: { message: Message; emoji: string; add: boolean }) => {
      const params = { path: { id: message.id, emoji } };
      const path = "/api/v1/messages/{id}/reactions/{emoji}";
      return unwrap(
        add ? api.messaging.PUT(path, { params }) : api.messaging.DELETE(path, { params }),
      );
    },
    onMutate: ({ message, emoji, add }) =>
      changeMessage(queryClient, message.id, (it) => withReaction(it, emoji, me.id, add)),
    onError: (error, { message, emoji, add }) => {
      changeMessage(queryClient, message.id, (it) => withReaction(it, emoji, me.id, !add));
      toast(errorText(error));
    },
  });
}

export function useEditMessage() {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ message, text }: { message: Message; text: string }) =>
      unwrap(
        api.messaging.PATCH("/api/v1/messages/{id}", {
          params: { path: { id: message.id } },
          body: { text },
        }),
      ),
    onMutate: ({ message, text }) => {
      const before = findMessage(queryClient, message.id) ?? message;
      const editedAt = new Date().toISOString();
      changeMessage(queryClient, message.id, (it) => ({ ...it, text, editedAt }));
      return before;
    },
    onError: (error, { message }, before) => {
      if (before) {
        const { text, editedAt } = before;
        changeMessage(queryClient, message.id, (it) => ({
          ...it,
          text,
          ...(editedAt !== undefined && { editedAt }),
        }));
      }
      toast(errorText(error));
    },
  });
}

export function useDeleteMessage() {
  const api = useApi();
  return useMutation({
    // Not shown before the server agrees: the live event does that.
    mutationFn: (message: Message) =>
      unwrap(
        api.messaging.DELETE("/api/v1/messages/{id}", { params: { path: { id: message.id } } }),
      ),
    onError: (error) => toast(errorText(error)),
  });
}

export function useCreateChannel(workspaceId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: {
      name: string;
      topic?: string;
      visibility: "PUBLIC" | "PRIVATE";
      memberIds: string[];
    }) =>
      unwrap(
        api.messaging.POST("/api/v1/workspaces/{workspaceId}/channels", {
          params: { path: { workspaceId } },
          body,
        }),
      ),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: chatKeys.channels(workspaceId) }),
  });
}

export function useOpenDm(workspaceId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (users: User[]) =>
      unwrap(
        api.messaging.POST("/api/v1/workspaces/{workspaceId}/dms", {
          params: { path: { workspaceId } },
          body: { userIds: users.map((it) => it.id) },
        }),
      ),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: chatKeys.channels(workspaceId) }),
  });
}

export function useChangeChannel(channelId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: { name?: string; topic?: string; archived?: boolean }) =>
      unwrap(
        api.messaging.PATCH("/api/v1/channels/{id}", {
          params: { path: { id: channelId } },
          body,
        }),
      ),
    onSuccess: () => refreshChannel(queryClient, channelId),
  });
}

export function useAddMembers(channelId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (userIds: string[]) =>
      unwrap(
        api.messaging.POST("/api/v1/channels/{id}/members", {
          params: { path: { id: channelId } },
          body: { userIds },
        }),
      ),
    onSuccess: () => refreshChannel(queryClient, channelId),
  });
}

/** Removes someone else, or leaves the channel. */
export function useMute(channelId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (muted: boolean) =>
      unwrap(
        api.messaging.PUT("/api/v1/channels/{id}/mute", {
          params: { path: { id: channelId } },
          body: { muted },
        }),
      ),
    onSuccess: (_, muted) => setMuted(queryClient, channelId, muted),
  });
}

export function useRemoveMember(channelId: string) {
  const api = useApi();
  const queryClient = useQueryClient();
  const me = useMe();
  return useMutation({
    mutationFn: (userId: string) =>
      unwrap(
        api.messaging.DELETE("/api/v1/channels/{id}/members/{userId}", {
          params: { path: { id: channelId, userId } },
        }),
      ),
    onSuccess: async (_, userId) => {
      if (userId === me.id) forgetChannel(queryClient, channelId);
      else await refreshChannel(queryClient, channelId);
    },
  });
}

function refreshChannel(queryClient: QueryClient, channelId: string) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: chatKeys.channel(channelId) }),
    queryClient.invalidateQueries({ queryKey: chatKeys.members(channelId) }),
    queryClient.invalidateQueries({ queryKey: chatKeys.channelLists }),
  ]);
}

/** Tells the others in all our workspaces that we are here. */
export function reportPresence(socket: ChatSocket) {
  socket.send("/app/presence", { status: document.hasFocus() ? "online" : "away" });
}

/** Who is online in a workspace, kept up to date. */
export function usePresence(workspaceId: string) {
  const api = useApi();
  const socket = useSocket();
  // It may be new to us, and then nobody there has heard of us yet.
  useEffect(() => reportPresence(socket), [socket, workspaceId]);
  const queryClient = useQueryClient();
  const topic = `/topic/workspaces/${workspaceId}/presence`;
  const queryKey = chatKeys.presence(workspaceId);
  useTopic(topic, queryKey);
  useCatchUp(topic, () => queryClient.invalidateQueries({ queryKey }));
  const { data, dataUpdatedAt } = useQuery({
    queryKey,
    staleTime: 0,
    queryFn: async () =>
      (
        await unwrap(
          api.messaging.GET("/api/v1/workspaces/{workspaceId}/presence", {
            params: { path: { workspaceId } },
          }),
        )
      ).items,
  });
  useEffect(() => {
    if (data) {
      useChatStore.setState({
        presence: Object.fromEntries(data.map((it) => [it.userId, it.status])),
      });
    }
    // Also for the same answer as last time: events have changed the store since.
  }, [data, dataUpdatedAt]);
}
