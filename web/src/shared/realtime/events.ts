import type { Channel, Message, Notification, PresenceStatus } from "@collab/api-client";

/** What the server sends over the chat socket: see "Event envelope" in the Messaging doc. */
export type LiveEvent = { id: string; ts: string } & (
  | { type: "message.created"; data: Message }
  | {
      type: "message.edited";
      data: { messageId: string; channelId: string; text: string; editedAt: string };
    }
  | { type: "message.deleted"; data: { messageId: string; channelId: string } }
  | {
      type: "reaction.changed";
      data: { messageId: string; emoji: string; count: number; userIds: string[] };
    }
  | {
      type: "thread.updated";
      data: { rootId: string; replyCount: number; lastReplyAt: string; participantIds: string[] };
    }
  | { type: "typing"; data: { channelId: string; userId: string } }
  | { type: "channel.updated"; data: Channel }
  | {
      type: "channel.member-joined" | "channel.member-left";
      data: { channelId: string; userId: string };
    }
  | {
      type: "unread.changed";
      data: { channelId: string; unreadCount: number; mentionCount: number };
    }
  | { type: "channel.mute-changed"; data: { channelId: string; muted: boolean } }
  | {
      type: "presence.changed";
      data: { changes: { userId: string; status: PresenceStatus | "offline" }[] };
    }
  | {
      type: "channel.activity";
      data: {
        channelId: string;
        messageId: string;
        threadRootId?: string | null;
        authorId: string;
        /** By name. */
        mentionsYou: boolean;
        mentionsEveryone: boolean;
      };
    }
  | { type: "workspace.deleted"; data: { workspaceId: string } }
  | { type: "workspace.restored"; data: { workspaceId: string } }
  | { type: "access.revoked"; data: { channelId?: string | null; workspaceId?: string | null } }
  | { type: "notification.created"; data: Notification }
  | { type: "resync"; data: object }
);

/** The answer to a message that was sent over the socket. */
export type Ack = { clientId: string } & (
  { messageId: string; createdAt: string; error?: undefined } | { error: string }
);
