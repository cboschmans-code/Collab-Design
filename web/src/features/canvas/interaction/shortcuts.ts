import type { Commands } from "../commands";
import { type EditorStore, type Tool } from "../editorState";
import type { CanvasSession } from "../session/CanvasSession";
import type { Interaction } from "./Interaction";

export const TOOL_KEYS: Record<Tool, string> = {
  select: "V",
  hand: "H",
  rect: "R",
  ellipse: "O",
  text: "T",
  frame: "F",
  connector: "C",
  comment: "M",
};
const TOOLS = new Map(
  (Object.entries(TOOL_KEYS) as [Tool, string][]).map(([tool, key]) => [key.toLowerCase(), tool]),
);
const ARROWS: Partial<Record<string, { x: number; y: number }>> = {
  ArrowLeft: { x: -1, y: 0 },
  ArrowRight: { x: 1, y: 0 },
  ArrowUp: { x: 0, y: -1 },
  ArrowDown: { x: 0, y: 1 },
};

export interface ShortcutTarget {
  session: CanvasSession;
  editor: EditorStore;
  commands: Commands;
  interaction: Interaction;
  fit: () => void;
  zoomBy: (factor: number) => void;
  zoomTo: (zoom: number) => void;
  chooseImage: () => void;
  /** Not in an old version. */
  canComment: boolean;
}

/** Whether a key is meant for something else on the page: a field, a menu, a dialog. */
export function isForSomethingElse({ target }: Event): boolean {
  if (!(target instanceof Element)) return false;
  return (
    target.closest("input, textarea, select, [contenteditable], [role=dialog], [role=menu]") !==
    null
  );
}

/** Does what a key stands for. Returns whether there was something to do. */
export function onShortcut(event: KeyboardEvent, on: ShortcutTarget): boolean {
  const { session, editor, commands } = on;
  const key = event.key.length === 1 ? event.key.toLowerCase() : event.key;
  const canEdit = session.readOnly() === null;
  const ctrl = event.ctrlKey || event.metaKey;
  if (event.altKey) return false;

  if (ctrl) {
    const what: Record<string, () => void> = {
      z: () => (event.shiftKey ? session.redo() : session.undo()),
      y: () => session.redo(),
      a: () => commands.selectAll(),
      d: () => commands.duplicate(),
      "]": () => commands.arrange("forward"),
      "[": () => commands.arrange("backward"),
      "=": () => on.zoomBy(1.25),
      "+": () => on.zoomBy(1.25),
      "-": () => on.zoomBy(0.8),
      "0": () => on.zoomTo(1),
      ...(event.shiftKey && canEdit && { k: on.chooseImage }),
    };
    if (!Object.hasOwn(what, key)) return false;
    what[key]?.();
    return true;
  }

  const arrow = ARROWS[key];
  if (arrow) {
    const step = event.shiftKey ? 10 : 1;
    commands.nudge({ x: arrow.x * step, y: arrow.y * step });
    return true;
  }
  const tool = TOOLS.get(key);
  if (tool && !event.shiftKey) {
    if (tool === "comment" ? on.canComment : canEdit || tool === "select" || tool === "hand")
      editor.setState({ tool });
    return true;
  }
  switch (key) {
    case "Escape":
      if (on.interaction.isBusy) on.interaction.cancel();
      else if (editor.getState().tool === "select") commands.select([]);
      editor.setState({ tool: "select", following: null, draft: null });
      return true;
    case "Delete":
    case "Backspace":
      commands.remove();
      return true;
    case "]":
      commands.arrange("front");
      return true;
    case "[":
      commands.arrange("back");
      return true;
    case "Enter": {
      const [node, ...others] = commands.selected();
      if (!canEdit || node?.type !== "text" || others.length > 0) return false;
      editor.setState({ editing: node.id });
      return true;
    }
    default:
      // Not by its character: with Shift, that differs per keyboard.
      if (event.code !== "Digit1" || !event.shiftKey) return false;
      on.fit();
      return true;
  }
}
