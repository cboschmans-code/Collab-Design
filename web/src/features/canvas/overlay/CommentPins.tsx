import type { PlainNode } from "@collab/canvas-model";
import { MessageCircle } from "lucide-react";
import { useStore } from "zustand";
import { UserAvatar, useUserName } from "@/shared/users";
import { useThreads } from "../commentQueries";
import { useEditor, useEditorState, useView } from "../context";
import type { CommentPlace } from "../editorState";
import { placeOf } from "../interaction/commentPlace";
import type { CanvasStage } from "../scene/CanvasStage";

/** Where people wrote something about the page. */
export function CommentPins({ stage }: { stage: CanvasStage }) {
  const { editor } = useEditor();
  const { view } = useView();
  const camera = useStore(stage.camera);
  const pageId = useEditorState((it) => it.pageId);
  const active = useEditorState((it) => it.thread);
  const draft = useEditorState((it) => it.draft);
  const preview = useEditorState((it) => it.preview);
  const open = useThreads(false).data ?? [];
  const isElsewhere = active !== null && !open.some((it) => it.id === active);
  const resolved = useThreads(true, isElsewhere).data ?? [];
  const threads = [...open, ...resolved.filter((it) => it.id === active)];

  // They come along while their node is being dragged.
  const lookup = (id: string) => {
    const node = view.node(id);
    const changes = preview.get(id);
    return node && changes ? ({ ...node, ...changes } as PlainNode) : node;
  };
  const styleOf = (place: CommentPlace) => {
    const at = place.pageId === pageId ? placeOf(place, lookup) : null;
    if (!at) return null;
    const { x, y, zoom } = camera;
    return {
      transform: `translate(${(at.x - x) * zoom}px, ${(at.y - y) * zoom}px) translateY(-100%)`,
    };
  };
  const draftStyle = draft && styleOf(draft);
  return (
    <div className="pointer-events-none absolute inset-0 overflow-hidden">
      {threads.map((it) => {
        const style = styleOf(it);
        return (
          style && (
            <Pin
              key={it.id}
              authorId={it.startedBy}
              isActive={it.id === active}
              style={style}
              onClick={() => editor.setState({ thread: it.id, panel: "comments", draft: null })}
            />
          )
        );
      })}
      {draftStyle && (
        <span
          className="absolute top-0 left-0 rounded-full rounded-bl-none bg-accent p-1.5 text-white shadow"
          style={draftStyle}
        >
          <MessageCircle size={18} />
        </span>
      )}
    </div>
  );
}

function Pin({
  authorId,
  isActive,
  style,
  onClick,
}: {
  authorId: string;
  isActive: boolean;
  style: { transform: string };
  onClick: () => void;
}) {
  const name = useUserName(authorId);
  return (
    <button
      type="button"
      aria-label={`Comment by ${name}`}
      aria-pressed={isActive}
      title={`Comment by ${name}`}
      onClick={onClick}
      style={style}
      className={`pointer-events-auto absolute top-0 left-0 rounded-full rounded-bl-none p-1 shadow ${isActive ? "z-10 bg-accent" : "bg-white hover:bg-slate-100"}`}
    >
      <UserAvatar id={authorId} size={22} />
    </button>
  );
}
