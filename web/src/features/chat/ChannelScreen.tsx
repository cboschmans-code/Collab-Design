import type { Channel, Workspace } from "@collab/api-client";
import { Users } from "lucide-react";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useParams, useSearchParams } from "react-router";
import { useStore } from "zustand";
import { DropZone } from "@/features/assets";
import { useCurrentWorkspace } from "@/features/workspaces";
import { ApiError, errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { remember } from "@/shared/lib";
import { Button, Notice, toast } from "@/shared/ui";
import { ChannelDetailsDialog } from "./channels/ChannelDetailsDialog";
import { ChannelIcon, useChannelName } from "./channels/ChannelName";
import { useOutbox } from "./context";
import { Composer } from "./messages/Composer";
import { MessageList } from "./messages/MessageList";
import { ThreadPanel } from "./messages/ThreadPanel";
import { TypingLine } from "./messages/TypingLine";
import { useAttachHere } from "./messages/useAttachHere";
import { historyMessages } from "./model/cache";
import { buildRows } from "./model/rows";
import { useChatStore } from "./model/store";
import {
  useAddMembers,
  useChannel,
  useHistory,
  useLiveChannel,
  useMarkRead,
  useThreadOf,
} from "./queries";

export function ChannelScreen() {
  const { channelId = "" } = useParams();
  const workspace = useCurrentWorkspace();
  const { data: channel, error, refetch } = useChannel(channelId);

  if (error instanceof ApiError && (error.status === 404 || error.status === 400)) {
    return (
      <Notice title="Channel not found">
        <p className="text-slate-600">It does not exist, or you cannot see it.</p>
      </Notice>
    );
  }
  if (error && !channel) {
    return (
      <Notice title="This channel did not load">
        <Button onClick={() => void refetch()}>Try again</Button>
      </Notice>
    );
  }
  if (!workspace || !channel) return null;
  return <OpenChannel key={channel.id} channel={channel} workspace={workspace} />;
}

const READ_DELAY_MS = 2_000;

function OpenChannel({ channel, workspace }: { channel: Channel; workspace: Workspace }) {
  const me = useMe();
  const outbox = useOutbox();
  const name = useChannelName(channel);
  const [params, setParams] = useSearchParams();
  const [showDetails, setShowDetails] = useState(false);
  const threadId = params.get("thread");
  const messageId = params.get("m");
  // In a thread, `m` is the reply. The channel then stays at its newest messages.
  const around = threadId ? null : messageId;
  const history = useHistory(channel.id, around);
  const pending = useStore(outbox.store, (it) => it.messages);
  // Where the user had read to when they came here. The line does not move while they read.
  const [lastRead] = useState(channel.membership?.lastReadMessageId);
  const joined = !!channel.membership;

  useLiveChannel(channel.id);
  useEffect(() => {
    useChatStore.setState({ viewing: channel.id });
    remember(`channel.${workspace.id}`, channel.id);
    return () => useChatStore.setState({ viewing: null });
  }, [channel.id, workspace.id]);
  const onSeen = useReadMarker(channel);
  const { attach } = useAttachHere(channel);

  const messages = useMemo(() => historyMessages(history.data), [history.data]);
  const rows = useMemo(
    () =>
      buildRows(
        messages,
        pending.filter((it) => it.channelId === channel.id && !it.threadRootId),
        { me: me.id, timezone: me.timezone, lastRead: lastRead ?? null },
      ),
    [messages, pending, channel.id, me.id, me.timezone, lastRead],
  );

  // Search results and other links do not always say that a message is a reply.
  const shownHere = !around || !history.data || messages.some((it) => it.id === around);
  const threadOf = useThreadOf(shownHere ? null : around);
  useEffect(() => {
    if (threadOf && around) setParams({ thread: threadOf, m: around }, { replace: true });
  }, [threadOf, around, setParams]);

  const openThread = (rootId: string) => setParams({ thread: rootId });
  const backToChannel = () => setParams({});

  return (
    <div className="relative flex min-h-0 min-w-0 flex-1">
      <DropZone
        enabled={joined && !channel.archived}
        label={`Drop files to add them to your message to ${messagePlace(channel, name)}`}
        onFiles={attach}
        className="flex min-w-0 flex-1 flex-col"
      >
        <header className="flex items-center gap-3 border-b border-slate-200 px-4 py-2">
          <h1 className="flex min-w-0 items-center gap-1 font-semibold">
            {channel.kind === "CHANNEL" && <ChannelIcon channel={channel} />}
            <span className="truncate">{name}</span>
          </h1>
          <p className="min-w-0 flex-1 truncate text-sm text-slate-600">{channel.topic}</p>
          <button
            type="button"
            aria-label={`Details, ${channel.memberCount} members`}
            onClick={() => setShowDetails(true)}
            className="flex items-center gap-1 rounded border border-slate-300 px-2 py-0.5 text-sm hover:bg-slate-50"
          >
            <Users size={14} /> {channel.memberCount}
          </button>
        </header>
        {history.isError && !history.data ? (
          <Notice title="The messages did not load">
            <Button onClick={() => void history.refetch()}>Try again</Button>
          </Notice>
        ) : !history.data ? (
          <div className="flex-1" aria-busy />
        ) : rows.length === 0 ? (
          <div className="flex flex-1 items-end p-4 text-slate-600">
            {channel.kind === "DM"
              ? `This is the start of your conversation with ${name}.`
              : `This is the start of #${name}.`}
          </div>
        ) : (
          <MessageList
            key={around ?? "newest"}
            rows={rows}
            workspace={workspace}
            canPost={joined && !channel.archived}
            target={around}
            hasOlder={history.hasNextPage && !history.isFetching}
            hasNewer={history.hasPreviousPage}
            onLoadOlder={() => void history.fetchNextPage()}
            onLoadNewer={() => {
              if (!history.isFetching) void history.fetchPreviousPage();
            }}
            onJumpToNewest={backToChannel}
            onOpenThread={openThread}
            onSeen={onSeen}
          />
        )}
        <TypingLine channelId={channel.id} />
        {channel.archived ? (
          <p className="mx-4 mb-4 rounded-lg bg-slate-100 px-4 py-3 text-sm text-slate-600">
            This channel is archived. You can read it, but not post.
          </p>
        ) : joined ? (
          <Composer
            channel={channel}
            placeholder={`Message ${messagePlace(channel, name)}`}
            {...(around && { onSend: backToChannel })}
          />
        ) : (
          <JoinBar channel={channel} name={name} />
        )}
      </DropZone>
      {threadId && (
        <ThreadPanel
          key={threadId}
          channel={channel}
          workspace={workspace}
          rootId={threadId}
          shown={messages}
          target={messageId}
          onClose={backToChannel}
        />
      )}
      {showDetails && (
        <ChannelDetailsDialog
          channel={channel}
          workspace={workspace}
          onClose={() => setShowDetails(false)}
        />
      )}
    </div>
  );
}

function messagePlace(channel: Channel, name: string): string {
  return channel.kind === "DM" ? name : `#${name}`;
}

/** Tells the server how far the user has read, a moment after the last message was seen. */
function useReadMarker(channel: Channel): (messageId: string) => void {
  const markRead = useMarkRead(channel.id);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const sent = useRef(channel.membership?.lastReadMessageId ?? "");
  const joined = !!channel.membership;
  useEffect(() => () => clearTimeout(timer.current), []);
  return useCallback(
    (messageId: string) => {
      if (!joined || messageId <= sent.current) return;
      clearTimeout(timer.current);
      timer.current = setTimeout(() => {
        markRead(messageId).then(
          () => {
            sent.current = messageId;
          },
          () => undefined, // the next message tries again
        );
      }, READ_DELAY_MS);
    },
    [joined, markRead],
  );
}

function JoinBar({ channel, name }: { channel: Channel; name: string }) {
  const me = useMe();
  const join = useAddMembers(channel.id);
  return (
    <div className="mx-4 mb-4 flex items-center justify-between rounded-lg bg-slate-100 px-4 py-3">
      <p className="text-sm">You are looking at #{name}. Join to post.</p>
      <Button
        look="primary"
        disabled={join.isPending}
        onClick={() => join.mutate([me.id], { onError: (error) => toast(errorText(error)) })}
      >
        Join
      </Button>
    </div>
  );
}
