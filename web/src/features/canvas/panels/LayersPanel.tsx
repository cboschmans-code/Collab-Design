import type { NodeType, PlainNode, Tree } from "@collab/canvas-model";
import { useVirtualizer } from "@tanstack/react-virtual";
import {
  Circle,
  Eye,
  EyeOff,
  Frame,
  Image,
  Lock,
  LockOpen,
  type LucideIcon,
  Spline,
  Square,
  Type,
} from "lucide-react";
import { type MouseEvent, useRef } from "react";
import { IconButton } from "@/shared/ui";
import { useCanEdit, useEditor, useEditorState, useView } from "../context";
import { EditableName, Panel } from "./Panel";

const ICONS: Record<NodeType, LucideIcon> = {
  rect: Square,
  ellipse: Circle,
  text: Type,
  image: Image,
  frame: Frame,
  connector: Spline,
};
const ROW_PX = 28;

/** Front to back, and what is in a frame below the frame. */
function rowsOf(tree: Tree<PlainNode>): { node: PlainNode; depth: number }[] {
  const rows: { node: PlainNode; depth: number }[] = [];
  const stack = (tree.children.get(null) ?? []).map((node) => ({ node, depth: 0 }));
  for (let row = stack.pop(); row; row = stack.pop()) {
    rows.push(row);
    const depth = row.depth + 1;
    stack.push(...(tree.children.get(row.node.id) ?? []).map((node) => ({ node, depth })));
  }
  return rows;
}

/** A text is best known by what it says. */
const nameOf = (node: PlainNode) =>
  node.type === "text" && node.name === "Text" && node.text.trim()
    ? node.text.trim().slice(0, 60)
    : node.name;

export function LayersPanel() {
  const { commands } = useEditor();
  const { view } = useView();
  const pageId = useEditorState((it) => it.pageId);
  const selection = useEditorState((it) => it.selection);
  const canEdit = useCanEdit();
  const scroller = useRef<HTMLDivElement>(null);
  const rows = rowsOf(view.tree(pageId ?? ""));
  // eslint-disable-next-line react-hooks/incompatible-library
  const list = useVirtualizer({
    count: rows.length,
    getScrollElement: () => scroller.current,
    estimateSize: () => ROW_PX,
    getItemKey: (index) => rows[index]?.node.id ?? index,
    overscan: 10,
    initialRect: { width: 240, height: 600 },
  });

  const onClick = (event: MouseEvent, id: string) => {
    const isSelected = selection.includes(id);
    if (!event.shiftKey && !event.ctrlKey && !event.metaKey) commands.select([id]);
    else commands.select(isSelected ? selection.filter((it) => it !== id) : [...selection, id]);
  };

  return (
    <Panel title="Layers" className="min-h-0 flex-1">
      <div ref={scroller} className="min-h-0 flex-1 overflow-y-auto px-1">
        {rows.length === 0 && <p className="px-2 text-sm text-slate-500">Nothing here yet</p>}
        <ul className="relative" style={{ height: list.getTotalSize() }}>
          {list.getVirtualItems().map(({ index, start }) => {
            const row = rows[index];
            if (!row) return null;
            const { node, depth } = row;
            const Icon = ICONS[node.type];
            const name = nameOf(node);
            const isSelected = selection.includes(node.id);
            return (
              <li
                key={node.id}
                className={`group absolute inset-x-0 top-0 flex items-center rounded text-sm ${isSelected ? "bg-accent-soft" : "hover:bg-slate-100"} ${node.visible ? "" : "text-slate-400"}`}
                style={{ height: ROW_PX, transform: `translateY(${start}px)` }}
              >
                <button
                  type="button"
                  aria-pressed={isSelected}
                  onClick={(event) => onClick(event, node.id)}
                  className="flex min-w-0 flex-1 items-center gap-2 py-1 text-left"
                  style={{ paddingLeft: 8 + Math.min(depth, 12) * 14 }}
                >
                  <Icon size={14} className="shrink-0 text-slate-500" />
                  <EditableName
                    name={name}
                    label="Name of the layer"
                    canEdit={canEdit}
                    onRename={(to) => commands.update([node.id], { name: to })}
                  />
                </button>
                {canEdit && (
                  <>
                    <IconButton
                      label={`${node.locked ? "Unlock" : "Lock"} ${name}`}
                      className={visibleWhen(node.locked)}
                      onClick={() => commands.update([node.id], { locked: !node.locked })}
                    >
                      {node.locked ? <Lock size={14} /> : <LockOpen size={14} />}
                    </IconButton>
                    <IconButton
                      label={`${node.visible ? "Hide" : "Show"} ${name}`}
                      className={visibleWhen(!node.visible)}
                      onClick={() => commands.update([node.id], { visible: !node.visible })}
                    >
                      {node.visible ? <Eye size={14} /> : <EyeOff size={14} />}
                    </IconButton>
                  </>
                )}
              </li>
            );
          })}
        </ul>
      </div>
    </Panel>
  );
}

const visibleWhen = (always: boolean) =>
  always ? "" : "opacity-0 group-hover:opacity-100 focus-visible:opacity-100";
