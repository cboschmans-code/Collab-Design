import { readCopies } from "@collab/canvas-model";
import { type ReactNode, type RefObject, useEffect, useEffectEvent, useRef, useState } from "react";
import { DropZone } from "@/features/assets";
import { useApi } from "@/shared/api";
import { toast } from "@/shared/ui";
import { useCanEdit, useEditor, useEditorState, useView } from "./context";
import { Interaction, type Keys } from "./interaction/Interaction";
import { isForSomethingElse, onShortcut } from "./interaction/shortcuts";
import { Cursors } from "./overlay/Cursors";
import { NodeMenu } from "./overlay/NodeMenu";
import { TextEditor } from "./overlay/TextEditor";
import { CanvasStage } from "./scene/CanvasStage";
import { useImages } from "./useImages";

const NODES_TYPE = "application/x-collab-nodes+json";
const keysOf = ({ shiftKey, ctrlKey, metaKey }: MouseEvent): Keys => ({
  shift: shiftKey,
  ctrl: ctrlKey || metaKey,
});

/** The canvas, with what lies on top of it, and everything one does with a pointer or the keyboard. */
export function Stage({
  workspaceId,
  imageInput,
  onStage,
  overlay,
}: {
  workspaceId: string;
  imageInput: RefObject<HTMLInputElement | null>;
  onStage: (stage: CanvasStage | null) => void;
  /** The comments on top of it. Without, as in an old version, nobody can comment. */
  overlay?: (stage: CanvasStage) => ReactNode;
}) {
  const api = useApi();
  const { session, editor, commands } = useEditor();
  const canEdit = useCanEdit();
  const canComment = overlay !== undefined;
  const host = useRef<HTMLDivElement>(null);
  const [stage, setStage] = useState<CanvasStage | null>(null);
  const [failed, setFailed] = useState(false);
  const { addImages, uploading } = useImages(workspaceId);
  const showStage = useEffectEvent((it: CanvasStage | null) => {
    setStage(it);
    onStage(it);
  });

  useEffect(() => {
    let gone = false;
    let opened: CanvasStage | null = null;
    if (!host.current) return;
    CanvasStage.open(host.current, { session, editor, api }).then(
      (it) => {
        if (gone) return it.destroy();
        opened = it;
        showStage(it);
      },
      (error: unknown) => {
        console.error("The canvas cannot be drawn", error);
        if (!gone) setFailed(true);
      },
    );
    return () => {
      gone = true;
      opened?.destroy();
      showStage(null);
    };
  }, [session, editor, api]);

  useEffect(
    () =>
      editor.subscribe(({ editing }, before) => {
        if (before.editing && editing !== before.editing) commands.removeIfEmpty(before.editing);
      }),
    [editor, commands],
  );

  const onFiles = useEffectEvent(addImages);
  useEffect(() => {
    const area = host.current;
    if (!stage || !area) return;
    const { presence } = session;
    const interaction = new Interaction(
      session,
      editor,
      commands,
      presence,
      () => stage.viewport.zoom,
    );
    const { canvas } = stage;
    let last = stage.viewport.center;
    const stop = new AbortController();
    const listen = { signal: stop.signal };

    canvas.addEventListener(
      "pointerdown",
      (event) => {
        area.focus();
        if (event.button !== 0 || !event.isPrimary) return;
        canvas.setPointerCapture(event.pointerId);
        interaction.down(stage.pointAt(event), keysOf(event));
      },
      listen,
    );
    canvas.addEventListener(
      "pointermove",
      (event) => {
        last = stage.pointAt(event);
        const { pageId, tool, spaceDown } = editor.getState();
        presence.send({ cursor: pageId ? { pageId, ...last } : null });
        if (event.isPrimary) interaction.move(last, keysOf(event));
        if (interaction.isBusy) return;
        const isPanning = tool === "hand" || spaceDown;
        area.style.cursor = isPanning ? "grab" : interaction.cursor(last);
      },
      listen,
    );
    canvas.addEventListener(
      "pointerup",
      (event) => {
        if (event.button === 0 && interaction.isBusy) {
          interaction.up(stage.pointAt(event), keysOf(event));
        }
      },
      listen,
    );
    canvas.addEventListener("pointercancel", () => interaction.cancel(), listen);
    canvas.addEventListener("pointerleave", () => presence.send({ cursor: null }), listen);
    canvas.addEventListener(
      "dblclick",
      (event) => interaction.doubleClick(stage.pointAt(event)),
      listen,
    );
    // Before the menu opens, because it is about the selection.
    area.addEventListener("contextmenu", (event) => interaction.contextMenu(stage.pointAt(event)), {
      ...listen,
      capture: true,
    });

    const target = {
      session,
      editor,
      commands,
      interaction,
      fit: () => stage.fit(),
      zoomBy: (factor: number) => stage.zoomBy(factor),
      zoomTo: (zoom: number) => stage.show(stage.viewport.center, zoom),
      canComment,
      chooseImage: () => imageInput.current?.click(),
    };
    window.addEventListener(
      "keydown",
      (event) => {
        if (event.defaultPrevented || isForSomethingElse(event)) return;
        const isOnButton = event.target instanceof Element && event.target.closest("button, a");
        if (event.code === "Space") {
          if (isOnButton) return; // that presses it
          editor.setState({ spaceDown: true });
          event.preventDefault();
        } else if (!(isOnButton && event.key === "Enter") && onShortcut(event, target)) {
          event.preventDefault();
        }
      },
      listen,
    );
    const release = () => editor.setState({ spaceDown: false });
    window.addEventListener("keyup", (event) => event.code === "Space" && release(), listen);
    window.addEventListener("blur", release, listen);

    const copy = (event: ClipboardEvent) => {
      if (isForSomethingElse(event) || !document.getSelection()?.isCollapsed) return false;
      const copies = commands.copy();
      if (!copies || !event.clipboardData) return false;
      event.clipboardData.setData(NODES_TYPE, JSON.stringify(copies));
      const texts = copies.nodes.flatMap((it) => (it.type === "text" ? [it.text] : []));
      event.clipboardData.setData("text/plain", texts.join("\n"));
      event.preventDefault();
      return true;
    };
    document.addEventListener("copy", copy, listen);
    document.addEventListener("cut", (event) => copy(event) && commands.remove(), listen);
    document.addEventListener(
      "paste",
      (event) => {
        const data = event.clipboardData;
        if (!data || isForSomethingElse(event) || session.readOnly()) return;
        event.preventDefault();
        const copies = readCopies(parse(data.getData(NODES_TYPE)));
        const text = data.getData("text/plain").trim();
        if (copies) {
          const isFromHere = copies.documentId === session.documentId;
          // Who can open this canvas may not be allowed to see the pictures of the other one.
          const nodes = copies.nodes.filter((it) => isFromHere || it.type !== "image");
          if (nodes.length < copies.nodes.length) {
            toast("Pictures cannot be copied to another canvas. Upload them here instead.");
          }
          commands.pasteAt({ ...copies, nodes }, last);
        } else if (data.files.length > 0) onFiles([...data.files], last);
        else if (text) commands.text(text, last, null);
      },
      listen,
    );
    return () => {
      stop.abort();
      interaction.cancel();
      presence.send({ cursor: null });
    };
  }, [stage, session, editor, commands, imageInput, canComment]);

  const { view } = useView();
  const pageId = useEditorState((it) => it.pageId);
  const background = view.pages.find((it) => it.id === pageId)?.background;
  const pointOf = useRef({ x: 0, y: 0 });
  return (
    <DropZone
      enabled={canEdit}
      label="Drop pictures here"
      onFiles={(files) => stage && addImages(files, stage.pointAt(clientPoint(pointOf.current)))}
      className="min-h-0 min-w-0 flex-1"
    >
      <NodeMenu>
        <div
          ref={host}
          tabIndex={0}
          role="application"
          aria-label="Canvas"
          onDragOver={(event) => {
            pointOf.current = { x: event.clientX, y: event.clientY };
          }}
          className="absolute inset-0 overflow-hidden outline-none"
          style={{ background }}
        >
          {stage && overlay?.(stage)}
          {stage && <Cursors stage={stage} />}
          {stage && <TextEditor stage={stage} />}
        </div>
      </NodeMenu>
      <input
        ref={imageInput}
        type="file"
        accept="image/*"
        multiple
        hidden
        aria-label="Choose pictures"
        onChange={({ target }) => {
          if (stage) addImages([...(target.files ?? [])], stage.viewport.center);
          target.value = "";
        }}
      />
      {uploading > 0 && (
        <p
          role="status"
          className="absolute bottom-4 left-4 rounded-md bg-slate-900 px-3 py-1.5 text-sm text-white"
        >
          Adding {uploading === 1 ? "a picture" : `${uploading} pictures`}…
        </p>
      )}
      {failed && (
        <p role="alert" className="absolute inset-0 m-auto h-fit w-fit max-w-md p-6 text-center">
          This browser cannot draw the canvas. Turn on hardware acceleration (WebGL) and try again.
        </p>
      )}
    </DropZone>
  );
}

const clientPoint = ({ x, y }: { x: number; y: number }) => ({ clientX: x, clientY: y });

function parse(json: string): unknown {
  try {
    return JSON.parse(json);
  } catch {
    return null;
  }
}
