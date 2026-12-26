import type { PresenceStatus } from "@collab/api-client";
import { create } from "zustand";

const TYPING_MS = 5_000;

interface ChatState {
  /** The channel on the screen. New messages there are not unread. */
  viewing: string | null;
  /** Who is not in here is offline. */
  presence: Record<string, PresenceStatus>;
  /** Per channel, who types and until when. */
  typing: Record<string, Record<string, number>>;
  /** Text that was not sent yet, per channel or thread. */
  drafts: Record<string, string>;
}

export const useChatStore = create<ChatState>(() => ({
  viewing: null,
  presence: {},
  typing: {},
  drafts: {},
}));

export function changePresence(changes: { userId: string; status: PresenceStatus | "offline" }[]) {
  useChatStore.setState(({ presence }) => {
    const statuses = new Map([
      ...Object.entries(presence),
      ...changes.map((it) => [it.userId, it.status] as const),
    ]);
    const online = [...statuses].filter(
      (it): it is [string, PresenceStatus] => it[1] !== "offline",
    );
    return { presence: Object.fromEntries(online) };
  });
}

export function setTyping(channelId: string, userId: string) {
  changeTyping(channelId, userId, Date.now() + TYPING_MS);
  setTimeout(() => {
    const until = useChatStore.getState().typing[channelId]?.[userId];
    if (until && until <= Date.now()) stopTyping(channelId, userId);
  }, TYPING_MS + 50);
}

export function stopTyping(channelId: string, userId: string) {
  if (useChatStore.getState().typing[channelId]?.[userId]) changeTyping(channelId, userId, null);
}

function changeTyping(channelId: string, userId: string, until: number | null) {
  useChatStore.setState(({ typing }) => {
    const { [userId]: _, ...others } = typing[channelId] ?? {};
    return { typing: { ...typing, [channelId]: until ? { ...others, [userId]: until } : others } };
  });
}

export function setDraft(place: string, text: string) {
  useChatStore.setState(({ drafts }) => ({ drafts: { ...drafts, [place]: text } }));
}
