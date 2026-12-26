import type { Channel } from "@collab/api-client";
import type { QueryClient } from "@tanstack/react-query";
import type { LiveEvent } from "@/shared/realtime";
import { workspaceDeleted, workspaceRestored, workspacesKeys } from "@/features/workspaces";
import { addMessage, changeMessage, setReaction } from "./cache";
import { chatKeys } from "./keys";
import { changePresence, setTyping, stopTyping } from "./store";

const REMEMBERED_EVENTS = 1_000;
const MAX_UNREAD = 99;

export interface LiveContext {
  queryClient: QueryClient;
  me: string;
  /** Whether the user is looking at this channel right now. */
  isViewing: (channelId: string) => boolean;
  /** One of our own messages came back, perhaps before its ack. */
  onOwnMessage: (clientId: string) => void;
}

/** Turns each live event into a change of what is on the screen. The only place that does. */
export function liveUpdates(context: LiveContext): (event: LiveEvent) => void {
  const seen = new Set<string>();
  // Also every channel of a workspace that is not open: asking at each message there is a flood.
  const askedFor = new Set<string>();
  return (event) => {
    if (seen.has(event.id)) return;
    seen.add(event.id);
    if (seen.size > REMEMBERED_EVENTS) {
      for (const oldest of seen) {
        seen.delete(oldest);
        break;
      }
    }
    apply(event, context, askedFor);
  };
}

function apply(
  event: LiveEvent,
  { queryClient, me, isViewing, onOwnMessage }: LiveContext,
  askedFor: Set<string>,
) {
  switch (event.type) {
    case "message.created": {
      const message = event.data;
      addMessage(queryClient, message);
      stopTyping(message.channelId, message.authorId);
      if (message.authorId === me) onOwnMessage(message.clientId);
      break;
    }
    case "message.edited": {
      const { messageId, text, editedAt } = event.data;
      changeMessage(queryClient, messageId, (it) => ({ ...it, text, editedAt }));
      break;
    }
    case "message.deleted":
      changeMessage(queryClient, event.data.messageId, (it) => ({
        ...it,
        text: "",
        deleted: true,
        reactions: [],
        assetIds: [],
      }));
      break;
    case "reaction.changed": {
      const { messageId, emoji, count, userIds } = event.data;
      changeMessage(queryClient, messageId, (it) => {
        // Only the first 20 are named, so with more we may be among the others.
        const before = it.reactions.find((reaction) => reaction.emoji === emoji)?.mine ?? false;
        const mine = userIds.includes(me) || (count > userIds.length && before);
        return setReaction(it, { emoji, count, userIds, mine });
      });
      break;
    }
    case "thread.updated": {
      const { rootId, ...thread } = event.data;
      changeMessage(queryClient, rootId, (it) => ({ ...it, ...thread }));
      break;
    }
    case "typing":
      if (event.data.userId !== me) setTyping(event.data.channelId, event.data.userId);
      break;
    case "channel.updated":
      changeChannel(queryClient, event.data.id, ({ membership, memberCount }) => ({
        ...event.data,
        memberCount: event.data.memberCount || memberCount,
        ...(membership && { membership }),
      }));
      break;
    case "channel.member-joined":
    case "channel.member-left": {
      const { channelId, userId } = event.data;
      if (userId === me) void queryClient.invalidateQueries({ queryKey: chatKeys.channelLists });
      void queryClient.invalidateQueries({ queryKey: chatKeys.channel(channelId) });
      void queryClient.invalidateQueries({ queryKey: chatKeys.members(channelId) });
      break;
    }
    case "unread.changed": {
      const { channelId, unreadCount, mentionCount } = event.data;
      setUnread(queryClient, channelId, () => ({ unreadCount, mentionCount }));
      break;
    }
    case "channel.mute-changed":
      setMuted(queryClient, event.data.channelId, event.data.muted);
      // Whether @here and @channel count as mentions depends on it.
      void queryClient.invalidateQueries({ queryKey: chatKeys.channelLists });
      break;
    case "channel.activity": {
      const { channelId, threadRootId, mentionsYou, mentionsEveryone } = event.data;
      if (threadRootId) break; // replies do not count as unread
      const viewing = isViewing(channelId);
      const known = changeChannel(queryClient, channelId, (it) => ({
        ...it,
        lastMessageAt: event.ts,
        ...(it.membership &&
          !viewing && {
            membership: {
              ...it.membership,
              unreadCount: Math.min(it.membership.unreadCount + 1, MAX_UNREAD),
              mentionCount: Math.min(
                it.membership.mentionCount +
                  (mentionsYou || (mentionsEveryone && !it.membership.muted) ? 1 : 0),
                MAX_UNREAD,
              ),
            },
          }),
      }));
      if (!known && !askedFor.has(channelId)) {
        askedFor.add(channelId);
        void queryClient.invalidateQueries({ queryKey: chatKeys.channelLists });
      }
      break;
    }
    case "presence.changed":
      changePresence(event.data.changes);
      break;
    case "workspace.deleted":
      workspaceDeleted(queryClient, event.data.workspaceId);
      break;
    case "workspace.restored":
      void workspaceRestored(queryClient);
      fetchAgain(queryClient);
      break;
    case "access.revoked":
      if (event.data.channelId) forgetChannel(queryClient, event.data.channelId);
      if (event.data.workspaceId) {
        void queryClient.invalidateQueries({ queryKey: workspacesKeys.all });
      }
      break;
    case "resync":
      fetchAgain(queryClient);
      break;
    default:
      // A type that is newer than this page.
      break;
  }
}

/** After a gap in the live events: whatever is on the screen may have changed. */
export function fetchAgain(queryClient: QueryClient) {
  void queryClient.invalidateQueries({ queryKey: chatKeys.all });
}

export function setUnread(
  queryClient: QueryClient,
  channelId: string,
  counts: () => { unreadCount: number; mentionCount: number },
) {
  changeChannel(queryClient, channelId, (it) =>
    it.membership ? { ...it, membership: { ...it.membership, ...counts() } } : it,
  );
}

export function setMuted(queryClient: QueryClient, channelId: string, muted: boolean) {
  changeChannel(queryClient, channelId, (it) =>
    it.membership ? { ...it, membership: { ...it.membership, muted } } : it,
  );
}

/** Returns whether the channel is in the list of a workspace. */
function changeChannel(
  queryClient: QueryClient,
  channelId: string,
  change: (channel: Channel) => Channel,
): boolean {
  let known = false;
  queryClient.setQueriesData<Channel[]>({ queryKey: chatKeys.channelLists }, (channels) => {
    if (!channels?.some((it) => it.id === channelId)) return channels;
    known = true;
    return channels.map((it) => (it.id === channelId ? change(it) : it));
  });
  queryClient.setQueryData<Channel>(chatKeys.channel(channelId), (it) => it && change(it));
  return known;
}

export function forgetChannel(queryClient: QueryClient, channelId: string) {
  queryClient.setQueriesData<Channel[]>({ queryKey: chatKeys.channelLists }, (channels) =>
    channels?.filter((it) => it.id !== channelId),
  );
  // Asks again: for a public channel that the user left, there is still something to see.
  void queryClient.resetQueries({ queryKey: chatKeys.channel(channelId) });
  void queryClient.resetQueries({ queryKey: chatKeys.history(channelId) });
}
