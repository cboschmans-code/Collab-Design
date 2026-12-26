import { multiply, pageMatrix, updateNodes } from "@collab/canvas-model";
import { useEffect, useRef } from "react";
import { useStore } from "zustand";
import { useEditor, useEditorState, useView } from "../context";
import type { CanvasStage } from "../scene/CanvasStage";
import { DEFAULT_INK, familyOf, weightOf } from "../scene/fonts";
import { PRECISE } from "../scene/preciseText";
import { bindText } from "./textBinding";

/** A real text field on top of the drawn text, so that typing works as everywhere else. */
export function TextEditor({ stage }: { stage: CanvasStage }) {
  const id = useEditorState((it) => it.editing);
  const { view } = useView();
  const node = id === null ? undefined : view.node(id);
  return node?.type === "text" ? <Field key={node.id} stage={stage} id={node.id} /> : null;
}

function Field({ stage, id }: { stage: CanvasStage; id: string }) {
  const { session, editor } = useEditor();
  const { view } = useView();
  const camera = useStore(stage.camera);
  const field = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    const it = field.current;
    if (!it) return;
    const unbind = bindText(it, session.doc, id, (change) =>
      session.type((doc) => {
        change(doc);
        // The field knows how high the text became.
        it.style.height = "0";
        const height = it.scrollHeight;
        it.style.height = "";
        if (height > 0) updateNodes(doc, new Map([[id, { height }]]));
      }),
    );
    it.focus();
    it.select();
    return unbind;
  }, [session, id]);

  const node = view.node(id);
  if (node?.type !== "text") return null;
  const { x, y, zoom } = camera;
  const matrix = multiply([zoom, 0, 0, zoom, -x * zoom, -y * zoom], pageMatrix(node, view.node));
  return (
    <textarea
      ref={field}
      aria-label="Text"
      spellCheck={false}
      onBlur={() => editor.setState((it) => (it.editing === id ? { editing: null } : it))}
      onKeyDown={(event) => {
        if (event.key === "Escape") editor.setState({ editing: null });
      }}
      className="absolute top-0 left-0 origin-top-left resize-none overflow-hidden bg-transparent p-0 wrap-anywhere whitespace-pre-wrap outline-none"
      style={{
        width: node.width,
        height: node.height,
        transform: `matrix(${matrix.join(",")})`,
        fontFamily: familyOf(node),
        fontSize: node.fontSize,
        fontWeight: weightOf(node),
        textRendering: PRECISE,
        lineHeight: node.lineHeight,
        textAlign: node.align,
        color: node.style.fill ?? DEFAULT_INK,
      }}
    />
  );
}
