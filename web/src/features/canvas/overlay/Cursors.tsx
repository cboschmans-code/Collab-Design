import { MousePointer2 } from "lucide-react";
import { useStore } from "zustand";
import { useEditor, useEditorState } from "../context";
import type { CanvasStage } from "../scene/CanvasStage";

/** Where the others are pointing. */
export function Cursors({ stage }: { stage: CanvasStage }) {
  const { session } = useEditor();
  const peers = useStore(session.peers);
  const pageId = useEditorState((it) => it.pageId);
  const { x, y, zoom } = useStore(stage.camera);
  return (
    <div className="pointer-events-none absolute inset-0 overflow-hidden">
      {peers.map(({ client, user, colour, cursor }) => {
        if (cursor?.pageId !== pageId || !cursor) return null;
        const at = `translate(${(cursor.x - x) * zoom}px, ${(cursor.y - y) * zoom}px)`;
        return (
          <div
            key={client}
            className="absolute top-0 left-0 transition-transform duration-75"
            style={{ transform: at }}
          >
            <MousePointer2 size={18} fill={colour} color="white" />
            <span
              className="ml-3 rounded px-1.5 py-0.5 text-xs whitespace-nowrap text-white"
              style={{ background: colour }}
            >
              {user.name}
            </span>
          </div>
        );
      })}
    </div>
  );
}
