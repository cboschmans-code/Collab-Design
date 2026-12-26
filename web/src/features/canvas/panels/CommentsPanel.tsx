import type { CanvasComment, CanvasThread } from "@collab/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { Check, MoreHorizontal, RotateCcw, X } from "lucide-react";
import { useState } from "react";
import { decodeMentions, MessageText } from "@/features/chat";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { dateTimeOf, whenOf } from "@/shared/lib";
import { Button, IconButton, Menu, MenuItem, Modal, toast } from "@/shared/ui";
import { knownUserName, UserAvatar, useUserName } from "@/shared/users";
import { useCommentChanges, useThreads } from "../commentQueries";
import { useEditor, useEditorState, useSessionState, useView } from "../context";
import { placeOf } from "../interaction/commentPlace";
import type { CanvasStage } from "../scene/CanvasStage";
import { CommentForm } from "./CommentForm";
import { Panel } from "./Panel";

export function CommentsPanel({
  workspaceId,
  stage,
}: {
  workspaceId: string;
  stage: CanvasStage | null;
}) {
  const { editor } = useEditor();
  const draft = useEditorState((it) => it.draft);
  const active = useEditorState((it) => it.thread);
  const [showResolved, setShowResolved] = useState(false);
  const open = useThreads(false);
  // Also for a link to one that was resolved since.
  const isElsewhere = active !== null && !!open.data && !open.data.some((it) => it.id === active);
  const resolved = useThreads(true, showResolved || isElsewhere);
  const { start } = useCommentChanges();
  const threads = [
    ...(open.data ?? []),
    ...(resolved.data ?? []).filter((it) => showResolved || it.id === active),
  ].sort((a, b) => b.createdAt.localeCompare(a.createdAt));

  return (
    <Panel
      title="Comments"
      className="min-h-0 flex-1"
      action={
        <IconButton label="Close" onClick={() => editor.setState({ panel: "properties" })}>
          <X size={14} />
        </IconButton>
      }
    >
      <label className="flex items-center gap-2 px-3 pb-2 text-xs text-slate-600">
        <input
          type="checkbox"
          checked={showResolved}
          onChange={(event) => setShowResolved(event.target.checked)}
        />
        Show resolved comments
      </label>
      <div className="flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto px-3 pb-3">
        {draft && (
          <CommentForm
            key={JSON.stringify(draft)}
            label="Write a comment"
            action="Comment"
            workspaceId={workspaceId}
            autoFocus
            onCancel={() => editor.setState({ draft: null })}
            onSend={async (body) => {
              const { id } = await start.mutateAsync({ place: draft, body });
              editor.setState({ draft: null, thread: id });
            }}
          />
        )}
        {open.isError && <p className="text-sm text-red-700">The comments did not load.</p>}
        {!draft && open.data && threads.length === 0 && (
          <p className="text-sm text-slate-600">
            No comments yet. Press M and click on the canvas to write one.
          </p>
        )}
        <ul className="flex flex-col gap-2">
          {threads.map((it) => (
            <li key={it.id}>
              <Thread
                thread={it}
                isActive={it.id === active}
                workspaceId={workspaceId}
                stage={stage}
              />
            </li>
          ))}
        </ul>
      </div>
    </Panel>
  );
}

function Thread({
  thread,
  isActive,
  workspaceId,
  stage,
}: {
  thread: CanvasThread;
  isActive: boolean;
  workspaceId: string;
  stage: CanvasStage | null;
}) {
  const me = useMe();
  const { editor } = useEditor();
  const { view } = useView();
  const pageId = useEditorState((it) => it.pageId);
  const access = useSessionState((it) => it.access);
  const { reply, resolve } = useCommentChanges();
  const { id, comments } = thread;
  const isResolved = !!thread.resolvedAt;
  const [first] = comments;
  if (!first) return null;

  const place = placeOf(thread, view.node);
  const page = view.pages.find((it) => it.id === thread.pageId);
  const where = !page || !place ? "What this was about is gone" : page.id !== pageId && page.name;
  const show = () => {
    editor.setState({ thread: isActive ? null : id });
    if (!isActive && page && place) stage?.goTo(page.id, place);
  };
  const mayResolve = access === "EDIT" || thread.startedBy === me.id;

  return (
    <article
      aria-label="Thread"
      aria-current={isActive || undefined}
      className={`rounded-lg border p-2 text-sm ${isActive ? "border-accent" : "border-slate-200"} ${isResolved ? "bg-slate-50" : ""}`}
    >
      {where && <p className="pb-1 text-xs text-slate-500">{where}</p>}
      <Comment comment={first} threadId={id} workspaceId={workspaceId} />
      {isActive &&
        comments
          .slice(1)
          .map((it) => (
            <Comment key={it.id} comment={it} threadId={id} workspaceId={workspaceId} />
          ))}
      <div className="flex items-center justify-between">
        <button
          type="button"
          aria-expanded={isActive}
          onClick={show}
          className="rounded px-1 text-xs text-accent hover:underline"
        >
          {isActive ? "Close" : repliesText(comments.length - 1)}
        </button>
        {mayResolve && (
          <IconButton
            label={isResolved ? "Reopen" : "Resolve"}
            disabled={resolve.isPending}
            onClick={() =>
              resolve.mutate(
                { threadId: id, resolved: !isResolved },
                {
                  onSuccess: () => !isResolved && isActive && editor.setState({ thread: null }),
                  onError: (error) => toast(errorText(error)),
                },
              )
            }
          >
            {isResolved ? <RotateCcw size={14} /> : <Check size={14} />}
          </IconButton>
        )}
      </div>
      {isActive && !isResolved && (
        <CommentForm
          label="Reply"
          action="Reply"
          workspaceId={workspaceId}
          onSend={(body) => reply.mutateAsync({ threadId: id, body })}
        />
      )}
    </article>
  );
}

const repliesText = (count: number) =>
  count === 0 ? "Reply" : count === 1 ? "1 reply" : `${count} replies`;

function Comment({
  comment,
  threadId,
  workspaceId,
}: {
  comment: CanvasComment;
  threadId: string;
  workspaceId: string;
}) {
  const me = useMe();
  const queryClient = useQueryClient();
  const name = useUserName(comment.authorId);
  const { edit, remove } = useCommentChanges();
  const [isEditing, setEditing] = useState(false);
  const [isDeleting, setDeleting] = useState(false);
  const path = { threadId, commentId: comment.id };
  return (
    <div className="pb-2">
      <div className="flex items-center gap-2">
        <UserAvatar id={comment.authorId} size={20} />
        <span className="truncate font-medium">{name}</span>
        <time
          dateTime={comment.createdAt}
          title={dateTimeOf(comment.createdAt, me.timezone)}
          className="text-xs whitespace-nowrap text-slate-500"
        >
          {whenOf(comment.createdAt, me.timezone)}
          {comment.editedAt && " (edited)"}
        </time>
        {comment.authorId === me.id && (
          <span className="ml-auto">
            <Menu
              align="end"
              trigger={<IconButton label="More" children={<MoreHorizontal size={14} />} />}
            >
              <MenuItem onSelect={() => setEditing(true)}>Edit</MenuItem>
              <MenuItem danger onSelect={() => setDeleting(true)}>
                Delete
              </MenuItem>
            </Menu>
          </span>
        )}
      </div>
      {isEditing ? (
        <CommentForm
          label="Edit comment"
          action="Save"
          workspaceId={workspaceId}
          initial={decodeMentions(comment.body, (id) => knownUserName(queryClient, id))}
          autoFocus
          onCancel={() => setEditing(false)}
          onSend={async (body) => {
            if (body !== comment.body) await edit.mutateAsync({ ...path, body });
            setEditing(false);
          }}
        />
      ) : (
        <div className="wrap-anywhere">
          <MessageText text={comment.body} everyone={false} />
        </div>
      )}
      {isDeleting && (
        <Modal title="Delete this comment?" onClose={() => setDeleting(false)}>
          <p>Nobody can read it any more.</p>
          <Button
            look="danger"
            className="self-end"
            disabled={remove.isPending}
            onClick={() =>
              remove.mutate(path, {
                onSuccess: () => setDeleting(false),
                onError: (error) => toast(errorText(error)),
              })
            }
          >
            Delete
          </Button>
        </Modal>
      )}
    </div>
  );
}
