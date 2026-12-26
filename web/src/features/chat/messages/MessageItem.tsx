import type { Message, Workspace } from "@collab/api-client";
import { Link2, MessageSquareText, Pencil, SmilePlus, Trash2 } from "lucide-react";
import { useState } from "react";
import { useMe } from "@/shared/auth";
import { dateTimeOf, shortTimeOf, timeOf } from "@/shared/lib";
import { Avatar, Button, IconButton, Modal, toast } from "@/shared/ui";
import { useUserName, useUserNames } from "@/shared/users";
import { useDeleteMessage, useReact } from "../queries";
import { EmojiPicker } from "./EmojiPicker";
import { MessageEditor } from "./MessageEditor";
import { MessageText } from "./MessageText";

const EDIT_WINDOW_MS = 24 * 3_600_000;

export function MessageItem({
  message,
  workspace,
  continues,
  canPost,
  highlighted = false,
  onOpenThread,
}: {
  message: Message;
  workspace: Workspace;
  /** Follows shortly after another message of the same person. */
  continues: boolean;
  canPost: boolean;
  highlighted?: boolean;
  /** Not in a thread itself. */
  onOpenThread?: ((rootId: string) => void) | undefined;
}) {
  const me = useMe();
  const name = useUserName(message.authorId);
  const react = useReact();
  const [editing, setEditing] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const own = message.authorId === me.id;
  const mayDelete = own || workspace.role === "OWNER" || workspace.role === "ADMIN";
  const time = timeOf(message.createdAt, me.timezone);

  const toggle = (emoji: string) => {
    const mine = message.reactions.find((it) => it.emoji === emoji)?.mine ?? false;
    react.mutate({ message, emoji, add: !mine });
  };

  function copyLink() {
    const { origin } = window.location;
    const place = message.threadRootId ? `thread=${message.threadRootId}&` : "";
    const link = `${origin}/w/${workspace.slug}/c/${message.channelId}?${place}m=${message.id}`;
    navigator.clipboard.writeText(link).then(
      () => toast("Link copied"),
      () => toast("The link could not be copied"),
    );
  }

  return (
    <article
      aria-label={`${name}, ${time}`}
      data-message={message.id}
      className={`group relative flex gap-3 px-4 hover:bg-slate-50 ${continues ? "py-0.5" : "pt-2 pb-0.5"} ${highlighted ? "bg-amber-50" : ""}`}
    >
      <div className="w-9 shrink-0">
        {continues ? (
          <span className="invisible block pt-0.5 text-right text-[0.65rem] text-slate-500 group-hover:visible">
            {shortTimeOf(message.createdAt, me.timezone)}
          </span>
        ) : (
          <Avatar id={message.authorId} name={name} />
        )}
      </div>
      <div className="min-w-0 flex-1">
        {!continues && (
          <p className="flex items-baseline gap-2">
            <span className="font-semibold">{name}</span>
            <time
              dateTime={message.createdAt}
              title={dateTimeOf(message.createdAt, me.timezone)}
              className="text-xs text-slate-500"
            >
              {time}
            </time>
          </p>
        )}
        {message.deleted ? (
          <p className="text-slate-500 italic">This message was deleted</p>
        ) : editing ? (
          <MessageEditor message={message} onClose={() => setEditing(false)} />
        ) : (
          <>
            <MessageText text={message.text} />
            {message.editedAt && <span className="text-xs text-slate-500">(edited)</span>}
          </>
        )}
        {message.assetIds.length > 0 && (
          <p className="text-sm text-slate-500">
            {message.assetIds.length} {message.assetIds.length === 1 ? "file" : "files"}
          </p>
        )}
        {message.reactions.length > 0 && <Reactions message={message} onToggle={toggle} />}
        {onOpenThread && message.replyCount > 0 && (
          <ThreadSummary message={message} onOpen={() => onOpenThread(message.id)} />
        )}
      </div>
      {!message.deleted && !editing && (
        <div className="absolute -top-3 right-3 z-10 flex rounded-md border border-slate-200 bg-white opacity-0 shadow-sm group-hover:opacity-100 focus-within:opacity-100 has-data-[state=open]:opacity-100">
          <EmojiPicker
            onPick={toggle}
            trigger={
              <IconButton label="Add a reaction">
                <SmilePlus size={16} />
              </IconButton>
            }
          />
          {onOpenThread && (
            <IconButton label="Reply in thread" onClick={() => onOpenThread(message.id)}>
              <MessageSquareText size={16} />
            </IconButton>
          )}
          <IconButton label="Copy link" onClick={copyLink}>
            <Link2 size={16} />
          </IconButton>
          {own && canPost && (
            <IconButton
              label="Edit"
              onClick={() =>
                Date.now() - Date.parse(message.createdAt) < EDIT_WINDOW_MS
                  ? setEditing(true)
                  : toast("Messages can only be edited for 24 hours.")
              }
            >
              <Pencil size={16} />
            </IconButton>
          )}
          {mayDelete && (
            <IconButton label="Delete" onClick={() => setDeleting(true)}>
              <Trash2 size={16} />
            </IconButton>
          )}
        </div>
      )}
      {deleting && <DeleteDialog message={message} onClose={() => setDeleting(false)} />}
    </article>
  );
}

function DeleteDialog({ message, onClose }: { message: Message; onClose: () => void }) {
  const remove = useDeleteMessage();
  return (
    <Modal title="Delete this message?" onClose={onClose}>
      <p className="text-sm text-slate-600">Nobody can read it any more. This cannot be undone.</p>
      <div className="flex justify-end gap-2">
        <Button onClick={onClose}>Cancel</Button>
        <Button
          look="danger"
          disabled={remove.isPending}
          onClick={() => remove.mutate(message, { onSettled: onClose })}
        >
          Delete
        </Button>
      </div>
    </Modal>
  );
}

function Reactions({ message, onToggle }: { message: Message; onToggle: (emoji: string) => void }) {
  return (
    <ul className="mt-1 flex flex-wrap gap-1">
      {message.reactions.map((it) => (
        <li key={it.emoji}>
          <ReactionButton reaction={it} onToggle={() => onToggle(it.emoji)} />
        </li>
      ))}
    </ul>
  );
}

function ReactionButton({
  reaction: { emoji, count, userIds, mine },
  onToggle,
}: {
  reaction: Message["reactions"][number];
  onToggle: () => void;
}) {
  const names = useUserNames(userIds);
  const others = count - names.length;
  return (
    <button
      type="button"
      aria-pressed={mine}
      title={names.join(", ") + (others > 0 ? ` and ${others} more` : "")}
      onClick={onToggle}
      className={`flex items-center gap-1 rounded-full border px-2 py-0.5 text-xs ${
        mine ? "border-accent bg-accent-soft" : "border-slate-200 bg-slate-50 hover:bg-slate-100"
      }`}
    >
      <span className="text-sm">{emoji}</span> {count}
    </button>
  );
}

function ThreadSummary({ message, onOpen }: { message: Message; onOpen: () => void }) {
  const me = useMe();
  const names = useUserNames(message.participantIds);
  return (
    <button
      type="button"
      onClick={onOpen}
      className="mt-1 flex items-center gap-1.5 rounded border border-transparent py-0.5 pr-2 text-sm hover:border-slate-200 hover:bg-white"
    >
      {message.participantIds.map((id, index) => (
        <Avatar key={id} id={id} name={names[index] ?? ""} size={20} />
      ))}
      <span className="font-medium text-accent">
        {message.replyCount} {message.replyCount === 1 ? "reply" : "replies"}
      </span>
      {message.lastReplyAt && (
        <span className="text-xs text-slate-500">
          last at {dateTimeOf(message.lastReplyAt, me.timezone)}
        </span>
      )}
    </button>
  );
}
