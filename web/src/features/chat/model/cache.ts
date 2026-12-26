import type { Message, MessagePage, ReplyList } from "@collab/api-client";
import type { InfiniteData, QueryClient } from "@tanstack/react-query";
import { chatKeys } from "./keys";

/** Where a page starts. Without any of these: at the newest message. */
export interface HistoryParam {
  before?: string;
  after?: string;
  around?: string;
}

/** Pages run from new to old, and so do the messages in them. */
export type History = InfiniteData<MessagePage, HistoryParam>;
/** Pages run from old to new. */
export type Replies = InfiniteData<ReplyList, string | undefined>;

/** Oldest first, each message once: pages can overlap after live changes. */
export function historyMessages(history: History | undefined): Message[] {
  const newestFirst = history?.pages.flatMap((it) => it.items) ?? [];
  return unique(newestFirst).reverse();
}

export function replyMessages(replies: Replies | undefined): Message[] {
  return unique(replies?.pages.flatMap((it) => it.items) ?? []);
}

function unique(messages: Message[]): Message[] {
  const seen = new Set<string>();
  return messages.filter((it) => !seen.has(it.id) && seen.add(it.id));
}

/** Adds a message at the end of its channel or thread, wherever that is loaded. */
export function addMessage(queryClient: QueryClient, message: Message) {
  if (message.threadRootId) {
    queryClient.setQueryData<Replies>(chatKeys.replies(message.threadRootId), (replies) =>
      replies ? withReply(replies, message) : undefined,
    );
  } else {
    queryClient.setQueriesData<History>(
      { queryKey: chatKeys.history(message.channelId) },
      (history) => (history ? withMessage(history, message) : undefined),
    );
  }
}

function withMessage(history: History, message: Message): History {
  const [newest, ...older] = history.pages;
  // Loaded around an older message: there is a gap, which fills when the user scrolls down.
  if (!newest || newest.hasNewer) return history;
  if (history.pages.some((page) => page.items.some((it) => it.id === message.id))) return history;
  // Live messages can arrive in another order than they were saved.
  const at = newest.items.findIndex((it) => it.id < message.id);
  const items = newest.items.toSpliced(at < 0 ? newest.items.length : at, 0, message);
  return { ...history, pages: [{ ...newest, items }, ...older] };
}

function withReply(replies: Replies, reply: Message): Replies {
  const last = replies.pages.at(-1);
  if (!last || last.nextCursor) return replies; // it comes with the pages that still have to load
  if (replies.pages.some((page) => page.items.some((it) => it.id === reply.id))) return replies;
  const items = [...last.items, reply].sort((a, b) => (a.id < b.id ? -1 : 1));
  return { ...replies, pages: [...replies.pages.slice(0, -1), { ...last, items }] };
}

/** Changes a message in every list it is in. */
export function changeMessage(
  queryClient: QueryClient,
  messageId: string,
  change: (message: Message) => Message,
) {
  for (const queryKey of [
    ["chat", "messages"],
    ["chat", "replies"],
  ]) {
    queryClient.setQueriesData<History | Replies>({ queryKey }, (data) => {
      if (!data?.pages.some((page) => page.items.some((it) => it.id === messageId))) return data;
      return {
        ...data,
        pages: data.pages.map((page) => ({
          ...page,
          items: page.items.map((it) => (it.id === messageId ? change(it) : it)),
        })),
      } as History | Replies;
    });
  }
}

export function findMessage(queryClient: QueryClient, messageId: string): Message | undefined {
  for (const queryKey of [
    ["chat", "messages"],
    ["chat", "replies"],
  ]) {
    for (const [, data] of queryClient.getQueriesData<History | Replies>({ queryKey })) {
      for (const page of data?.pages ?? []) {
        const found = page.items.find((it) => it.id === messageId);
        if (found) return found;
      }
    }
  }
  return undefined;
}

export function withReaction(message: Message, emoji: string, me: string, add: boolean): Message {
  const current = message.reactions.find((it) => it.emoji === emoji);
  if ((current?.mine ?? false) === add) return message;
  const userIds = (current?.userIds ?? []).filter((it) => it !== me);
  return setReaction(message, {
    emoji,
    count: (current?.count ?? 0) + (add ? 1 : -1),
    userIds: add ? [...userIds, me] : userIds,
    mine: add,
  });
}

/** Keeps the place of a reaction, so they do not jump around. One that nobody has left goes. */
export function setReaction(message: Message, reaction: Message["reactions"][number]): Message {
  const known = message.reactions.some((it) => it.emoji === reaction.emoji);
  const reactions = known
    ? message.reactions.map((it) => (it.emoji === reaction.emoji ? reaction : it))
    : [...message.reactions, reaction];
  return { ...message, reactions: reactions.filter((it) => it.count > 0) };
}
