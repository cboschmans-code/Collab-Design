import type { Channel } from "@collab/api-client";
import { beforeEach, describe, expect, test, vi } from "vitest";
import { type History, historyMessages, type Replies } from "@/features/chat/model/cache";
import { chatKeys } from "@/features/chat/model/keys";
import { liveUpdates } from "@/features/chat/model/realtime";
import { useChatStore } from "@/features/chat/model/store";
import { useGone, workspacesKeys } from "@/features/workspaces";
import type { LiveEvent } from "@/shared/realtime";
import { ADA, CHANNEL, channel, GRACE, id, message, queryClient } from "./samples";

type EventOf<T extends LiveEvent["type"]> = Extract<LiveEvent, { type: T }>["data"];

let client: ReturnType<typeof queryClient>;
let viewing: boolean;
let own: string[];
let apply: (event: LiveEvent) => void;
let events = 0;

const live = <T extends LiveEvent["type"]>(type: T, data: EventOf<T>, eventId = `e${++events}`) =>
  apply({ id: eventId, ts: "2026-12-26T12:30:00Z", type, data } as LiveEvent);

const history = (): History | undefined => client.getQueryData(chatKeys.messages(CHANNEL, null));
const texts = () => historyMessages(history()).map((it) => it.text);
const membership = () => client.getQueryData<Channel[]>(chatKeys.channels(id(1)))?.[0]?.membership;

beforeEach(() => {
  client = queryClient();
  viewing = false;
  own = [];
  useChatStore.setState({ typing: {}, presence: {} });
  apply = liveUpdates({
    queryClient: client,
    me: ADA,
    isViewing: () => viewing,
    onOwnMessage: (clientId) => own.push(clientId),
  });
  client.setQueryData<History>(chatKeys.messages(CHANNEL, null), {
    pages: [
      { items: [message(4), message(3)], hasOlder: true, hasNewer: false },
      { items: [message(2), message(1)], hasOlder: false, hasNewer: true },
    ],
    pageParams: [{}, { before: id(3) }],
  });
  client.setQueryData(chatKeys.channels(id(1)), [channel()]);
});

describe("messages", () => {
  test("a new one comes last, once, and in the order they were saved", () => {
    live("message.created", message(7));
    live("message.created", message(7));
    live("message.created", message(6));
    expect(texts()).toEqual(["text 1", "text 2", "text 3", "text 4", "text 6", "text 7"]);
  });

  test("are not added where newer ones still have to load", () => {
    const key = chatKeys.messages(CHANNEL, id(2));
    client.setQueryData<History>(key, {
      pages: [{ items: [message(2)], hasOlder: true, hasNewer: true }],
      pageParams: [{ around: id(2) }],
    });
    live("message.created", message(7));
    expect(historyMessages(client.getQueryData(key))).toHaveLength(1);
  });

  test("our own one tells the outbox", () => {
    live("message.created", message(5, { authorId: ADA, clientId: "mine" }));
    expect(own).toEqual(["mine"]);
  });

  test("edits and deletions", () => {
    live("message.edited", {
      messageId: id(2),
      channelId: CHANNEL,
      text: "better",
      editedAt: "2026-12-26T12:30:00Z",
    });
    live("message.deleted", { messageId: id(3), channelId: CHANNEL });
    expect(texts()).toEqual(["text 1", "better", "", "text 4"]);
    expect(historyMessages(history())[2]?.deleted).toBe(true);
  });

  test("replies go to their thread, not to the channel", () => {
    client.setQueryData<Replies>(chatKeys.replies(id(1)), {
      pages: [{ items: [], nextCursor: null }],
      pageParams: [undefined],
    });
    live("message.created", message(8, { threadRootId: id(1) }));
    live("thread.updated", {
      rootId: id(1),
      replyCount: 1,
      lastReplyAt: "2026-12-26T12:30:00Z",
      participantIds: [GRACE],
    });
    expect(texts()).toHaveLength(4);
    expect(historyMessages(history())[0]?.replyCount).toBe(1);
    expect(client.getQueryData<Replies>(chatKeys.replies(id(1)))?.pages[0]?.items).toHaveLength(1);
  });
});

test("reactions know which one is mine, also when not everyone is named", () => {
  const reactions = () => historyMessages(history())[0]?.reactions;
  const data = { messageId: id(1), emoji: "👍" };
  live("reaction.changed", { ...data, count: 2, userIds: [ADA, GRACE] });
  expect(reactions()).toMatchObject([{ count: 2, mine: true }]);
  live("reaction.changed", { ...data, count: 3, userIds: [GRACE] });
  expect(reactions()).toMatchObject([{ count: 3, mine: true }]);
  live("reaction.changed", { ...data, count: 1, userIds: [GRACE] });
  expect(reactions()).toMatchObject([{ count: 1, mine: false }]);
  live("reaction.changed", { ...data, count: 0, userIds: [] });
  expect(reactions()).toEqual([]);
});

describe("unread", () => {
  const activity = (more: Partial<EventOf<"channel.activity">> = {}, eventId?: string) =>
    live(
      "channel.activity",
      {
        channelId: CHANNEL,
        messageId: id(9),
        authorId: GRACE,
        mentionsYou: true,
        mentionsEveryone: false,
        ...more,
      },
      eventId,
    );

  test("counts each message once, but not replies or what is on the screen", () => {
    activity({}, "same");
    activity({}, "same");
    activity({ mentionsYou: false });
    activity({ threadRootId: id(1) });
    expect(membership()).toMatchObject({ unreadCount: 2, mentionCount: 1 });
    viewing = true;
    activity();
    expect(membership()).toMatchObject({ unreadCount: 2, mentionCount: 1 });
    live("unread.changed", { channelId: CHANNEL, unreadCount: 0, mentionCount: 0 });
    expect(membership()).toMatchObject({ unreadCount: 0, mentionCount: 0 });
  });

  test("in a muted channel counts only mentions by name", () => {
    activity({ mentionsYou: false, mentionsEveryone: true });
    expect(membership()).toMatchObject({ muted: false, unreadCount: 1, mentionCount: 1 });
    live("channel.mute-changed", { channelId: CHANNEL, muted: true });
    expect(membership()).toMatchObject({ muted: true });
    expect(client.getQueryState(chatKeys.channels(id(1)))?.isInvalidated).toBe(true);
    activity({ mentionsYou: false, mentionsEveryone: true });
    expect(membership()).toMatchObject({ unreadCount: 2, mentionCount: 1 });
    activity({ mentionsYou: true, mentionsEveryone: true });
    expect(membership()).toMatchObject({ unreadCount: 3, mentionCount: 2 });
  });

  test("in a channel we do not know yet: asks for the list, once", () => {
    const asked = vi.spyOn(client, "invalidateQueries");
    activity({ channelId: id(77) });
    expect(client.getQueryState(chatKeys.channels(id(1)))?.isInvalidated).toBe(true);
    // It can be in another workspace, and then it stays unknown.
    activity({ channelId: id(77) });
    activity({ channelId: id(77) });
    expect(asked).toHaveBeenCalledTimes(1);
    activity({ channelId: id(78) });
    expect(asked).toHaveBeenCalledTimes(2);
  });
});

test("a deleted workspace disappears, and is remembered for who has it open", () => {
  const acme = { id: id(1), name: "Acme", slug: "acme", role: "MEMBER", legalHold: false };
  client.setQueryData(workspacesKeys.all, [acme, { ...acme, id: id(2), slug: "other" }]);
  live("workspace.deleted", { workspaceId: id(1) });
  expect(client.getQueryData(workspacesKeys.all)).toMatchObject([{ slug: "other" }]);
  expect(useGone.getState().names).toEqual({ acme: "Acme" });
  live("workspace.restored", { workspaceId: id(1) });
  expect(client.getQueryState(workspacesKeys.all)?.isInvalidated).toBe(true);
});

test("lost access takes the channel away", () => {
  live("access.revoked", { channelId: CHANNEL });
  expect(client.getQueryData(chatKeys.channels(id(1)))).toEqual([]);
});

test("a changed channel keeps what is only ours", () => {
  const changed = channel({ name: "renamed" });
  delete changed.membership;
  live("channel.updated", changed);
  expect(client.getQueryData<Channel[]>(chatKeys.channels(id(1)))?.[0]?.name).toBe("renamed");
  expect(membership()).toBeDefined();
});

test("typing ends by itself, or with the message", () => {
  vi.useFakeTimers();
  const typing = () => Object.keys(useChatStore.getState().typing[CHANNEL] ?? {});
  live("typing", { channelId: CHANNEL, userId: ADA });
  expect(typing()).toEqual([]);
  live("typing", { channelId: CHANNEL, userId: GRACE });
  expect(typing()).toEqual([GRACE]);
  live("message.created", message(8));
  expect(typing()).toEqual([]);
  live("typing", { channelId: CHANNEL, userId: GRACE });
  vi.advanceTimersByTime(6_000);
  expect(typing()).toEqual([]);
});

test("ignores types it does not know, and starts over after a gap", () => {
  apply({ id: "x", ts: "", type: "party.started", data: {} } as unknown as LiveEvent);
  live("resync", {});
  expect(client.getQueryState(chatKeys.messages(CHANNEL, null))?.isInvalidated).toBe(true);
});
