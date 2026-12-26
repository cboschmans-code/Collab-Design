import type { Channel, Message, Workspace } from "@collab/api-client";
import { X } from "lucide-react";
import { useMemo } from "react";
import { useStore } from "zustand";
import { DropZone } from "@/features/assets";
import { useMe } from "@/shared/auth";
import { Button, IconButton, Notice } from "@/shared/ui";
import { useOutbox } from "../context";
import { historyMessages, replyMessages } from "../model/cache";
import { buildRows } from "../model/rows";
import { useHistory, useReplies } from "../queries";
import { Composer } from "./Composer";
import { MessageList } from "./MessageList";
import { useAttachHere } from "./useAttachHere";

export function ThreadPanel({
  channel,
  workspace,
  rootId,
  shown,
  target,
  onClose,
}: {
  channel: Channel;
  workspace: Workspace;
  rootId: string;
  /** The messages of the channel that are loaded. */
  shown: Message[];
  target: string | null;
  onClose: () => void;
}) {
  const me = useMe();
  const outbox = useOutbox();
  const root = useRoot(channel.id, rootId, shown);
  const replies = useReplies(rootId);
  const pending = useStore(outbox.store, (it) => it.messages);
  const { attach } = useAttachHere(channel, rootId);
  const canPost = !!channel.membership && !channel.archived;

  const rows = useMemo(() => {
    const messages = replyMessages(replies.data);
    return buildRows(
      root ? [root, ...messages] : messages,
      pending.filter((it) => it.threadRootId === rootId),
      { me: me.id, timezone: me.timezone },
    );
  }, [root, replies.data, pending, rootId, me.id, me.timezone]);

  return (
    <aside
      aria-label="Thread"
      className="absolute inset-0 z-20 flex flex-col border-l border-slate-200 bg-white lg:static lg:w-96"
    >
      <header className="flex items-center justify-between border-b border-slate-200 px-4 py-2">
        <h2 className="font-semibold">Thread</h2>
        <IconButton label="Close thread" onClick={onClose}>
          <X size={18} />
        </IconButton>
      </header>
      <DropZone
        enabled={canPost && !root?.deleted}
        label="Drop files to add them to your reply"
        onFiles={attach}
        className="flex min-h-0 flex-1 flex-col"
      >
        {replies.isError ? (
          <Notice title="This thread did not load">
            <Button onClick={() => void replies.refetch()}>Try again</Button>
          </Notice>
        ) : (
          // All pages first, so it opens at the newest reply.
          replies.data &&
          !replies.hasNextPage && (
            <MessageList rows={rows} workspace={workspace} canPost={canPost} target={target} />
          )
        )}
        {canPost && !root?.deleted && (
          <Composer channel={channel} threadRootId={rootId} placeholder="Reply" />
        )}
      </DropZone>
    </aside>
  );
}

/** The first message of a thread. It may be older than what the channel shows. */
function useRoot(channelId: string, rootId: string, shown: Message[]): Message | undefined {
  const inChannel = shown.find((it) => it.id === rootId);
  const around = useHistory(channelId, rootId, !inChannel);
  return inChannel ?? historyMessages(around.data).find((it) => it.id === rootId);
}
