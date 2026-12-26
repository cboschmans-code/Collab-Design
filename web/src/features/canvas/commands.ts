import {
  type Arrangement,
  arrange,
  contains,
  copyNodes,
  createNode,
  deleteNodes,
  type Lookup,
  moveNodes,
  type NewNode,
  type NodeChanges,
  type NodeCopies,
  pasteNodes,
  type PlainNode,
  type Point,
  setParent,
  union,
  updateNodes,
} from "@collab/canvas-model";
import type { EditorStore } from "./editorState";
import { isFree, pageBox } from "./interaction/hitTest";
import type { CanvasSession } from "./session/CanvasSession";

export const FILL = "#c7d2fe";
export const INK = "#1e293b";
const COPY_BY: Point = { x: 20, y: 20 };

/** What a person can do to a canvas. Each is one step to undo, and does nothing for who may not edit. */
export class Commands {
  constructor(
    private readonly session: CanvasSession,
    private readonly editor: EditorStore,
  ) {}

  private readonly lookup: Lookup = (id) => this.session.view.node(id);

  /** Those of the selection that still exist. */
  selected(): PlainNode[] {
    return this.editor
      .getState()
      .selection.map(this.lookup)
      .filter((it) => it !== undefined);
  }

  /** What a gesture or a key may change. Locked nodes can be selected in the list of layers only. */
  private movable(): string[] {
    return this.selected()
      .filter((it) => isFree(it, this.lookup))
      .map((it) => it.id);
  }

  select(ids: readonly string[]) {
    this.editor.setState({ selection: ids });
  }

  selectAll() {
    const { pageId } = this.editor.getState();
    if (!pageId) return;
    const top = this.session.view.tree(pageId).children.get(null) ?? [];
    this.select(top.filter((it) => isFree(it, this.lookup)).map((it) => it.id));
  }

  /** Adds a node in the frame that is there, and selects it. */
  create(node: Omit<NewNode, "pageId" | "parentId">, inFrame: string | null): string | null {
    const { pageId } = this.editor.getState();
    if (!pageId) return null;
    const id = this.session.edit((doc) => {
      const created = createNode(doc, { ...node, pageId });
      if (inFrame) setParent(doc, [created], inFrame);
      if (node.type === "frame") {
        // What was drawn around goes in.
        const inside = [...this.session.view.tree(pageId).all].filter((it) => {
          const box = it.id !== created && it.parentId === inFrame && pageBox(it, this.lookup);
          return box && it.type !== "connector" && isFree(it, this.lookup) && contains(node, box);
        });
        setParent(
          doc,
          inside.map((it) => it.id),
          created,
        );
      }
      return created;
    });
    if (id) this.select([id]);
    return id;
  }

  update(ids: readonly string[], changes: NodeChanges) {
    this.updateEach(new Map(ids.map((id) => [id, changes])));
  }

  /** For what changes many times in a row, such as a colour. Undone together. */
  updateSmoothly(ids: readonly string[], changes: NodeChanges) {
    this.session.type((doc) => updateNodes(doc, new Map(ids.map((id) => [id, changes]))));
  }

  updateEach(changes: ReadonlyMap<string, NodeChanges>) {
    this.session.edit((doc) => updateNodes(doc, changes));
  }

  /** @param into the frame they are dropped in, null for the page, undefined to leave them */
  move(ids: readonly string[], by: Point, into?: string | null) {
    this.session.edit((doc) => {
      moveNodes(doc, ids, by);
      if (into !== undefined) setParent(doc, ids, into);
    });
  }

  nudge(by: Point) {
    const ids = this.movable();
    if (ids.length > 0) this.move(ids, by);
  }

  remove() {
    const ids = this.movable();
    if (ids.length === 0) return;
    this.session.edit((doc) => deleteNodes(doc, ids));
    this.select([]);
  }

  arrange(how: Arrangement) {
    const ids = this.movable();
    if (ids.length > 0) this.session.edit((doc) => arrange(doc, ids, how));
  }

  copy(): NodeCopies | null {
    const { selection } = this.editor.getState();
    const copies = copyNodes(this.session.doc, this.session.documentId, selection);
    return copies.nodes.length > 0 ? copies : null;
  }

  duplicate() {
    const copies = this.copy();
    if (copies) this.paste(copies, COPY_BY);
  }

  /** Next to where they came from, or with their middle at a point. */
  paste(copies: NodeCopies, by: Point) {
    const { pageId } = this.editor.getState();
    if (!pageId) return;
    const ids = this.session.edit((doc) => pasteNodes(doc, copies, { pageId, by }));
    if (ids) this.select(ids);
  }

  pasteAt(copies: NodeCopies, middle: Point) {
    const outer = copies.nodes.filter((it) => it.parentId === null);
    const all = new Map(copies.nodes.map((it) => [it.id, it]));
    const box = union(
      outer.map((it) => pageBox(it, (id) => all.get(id))).filter((it) => it !== null),
    );
    if (!box) return;
    this.paste(copies, {
      x: Math.round(middle.x - box.x - box.width / 2),
      y: Math.round(middle.y - box.y - box.height / 2),
    });
  }

  text(text: string, at: Point, inFrame: string | null): string | null {
    return this.create(
      { type: "text", ...at, width: 200, height: 24, text, style: { fill: INK } },
      inFrame,
    );
  }

  /** Nobody can find a text without text again. */
  removeIfEmpty(id: string) {
    const node = this.lookup(id);
    if (node?.type === "text" && !node.text) this.session.edit((doc) => deleteNodes(doc, [id]));
  }

  image(
    assetId: string,
    name: string,
    box: { x: number; y: number; width: number; height: number },
  ) {
    return this.create({ type: "image", ...box, name, assetId }, null);
  }
}
