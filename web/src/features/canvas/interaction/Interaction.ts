import {
  type Box,
  boxAround,
  type ConnectorEnd,
  connectorPath,
  type Lookup,
  moved,
  type NodeChanges,
  outermost,
  type PlainNode,
  type Point,
  readNode,
  union,
} from "@collab/canvas-model";
import { type Commands, FILL, INK } from "../commands";
import { clearDrawing, type EditorStore, isPanning } from "../editorState";
import type { CanvasSession } from "../session/CanvasSession";
import type { PresenceSender } from "../session/presence";
import { anchorAt } from "./commentPlace";
import { type Corner, handleAt, resized, selectionFrame, type Side, turned } from "./handles";
import { type Hits, isFree, isShown, nearestAnchor, nodeAt, nodesIn, pageBox } from "./hitTest";
import { snap } from "./snapping";

export interface Keys {
  shift: boolean;
  /** Control, or Command on a Mac. */
  ctrl: boolean;
}

/** One press of the pointer, until it is let go. */
interface Gesture {
  move(at: Point, keys: Keys): void;
  end(at: Point, keys: Keys): void;
}

/** Less than this is a click with an unsteady hand. */
const DRAG_PX = 3;
const CLICK_SIZE = 100;

/**
 * Turns what the pointer does into edits. During a gesture nodes only look different, for this person
 * and through awareness for others; the document changes once, at the end. Positions are on the page.
 */
export class Interaction {
  #gesture: Gesture | null = null;
  readonly #lookup: Lookup;

  constructor(
    private readonly session: CanvasSession,
    private readonly editor: EditorStore,
    private readonly commands: Commands,
    private readonly presence: Pick<PresenceSender, "send">,
    private readonly zoom: () => number,
  ) {
    this.#lookup = (id) => session.view.node(id);
  }

  get isBusy() {
    return this.#gesture !== null;
  }

  down(at: Point, keys: Keys) {
    const state = this.editor.getState();
    if (!state.pageId || isPanning(state)) return;
    this.cancel();
    this.editor.setState({ editing: null });
    if (state.tool === "select") this.#gesture = this.#select(at, keys);
    else if (state.tool === "comment") this.#gesture = this.#comment(state.pageId);
    else if (this.session.readOnly()) this.editor.setState({ tool: "select" });
    else if (state.tool === "connector") this.#gesture = this.#connect(at);
    else if (state.tool === "text") this.#gesture = this.#write();
    else if (state.tool !== "hand") this.#gesture = this.#draw(state.tool, at);
  }

  move(at: Point, keys: Keys) {
    if (this.#gesture) this.#gesture.move(at, keys);
    else if (this.editor.getState().tool === "connector") {
      this.editor.setState({ target: this.#nodeFor(at)?.id ?? null });
    }
  }

  up(at: Point, keys: Keys) {
    const gesture = this.#gesture;
    this.#gesture = null;
    gesture?.end(at, keys);
    this.#clear();
  }

  cancel() {
    this.#gesture = null;
    this.#clear();
  }

  doubleClick(at: Point) {
    const node = nodeAt(at, this.#hits());
    if (node?.type === "text" && !this.session.readOnly()) {
      this.editor.setState({ selection: [node.id], editing: node.id });
    }
  }

  /** The menu is about what is under the pointer. */
  contextMenu(at: Point) {
    const node = nodeAt(at, this.#hits());
    if (!node) this.commands.select([]);
    else if (!this.editor.getState().selection.includes(node.id)) this.commands.select([node.id]);
  }

  /** What the pointer would do here, as a CSS cursor. */
  cursor(at: Point): string {
    const { tool } = this.editor.getState();
    if (tool === "text") return "text";
    if (tool !== "select") return "crosshair";
    const handle = this.#handleAt(at);
    if (handle === "rotate") return "grab";
    if (handle) return `${handle}-resize`;
    return nodeAt(at, this.#hits()) ? "move" : "default";
  }

  /** The frame that something dropped here goes into. */
  frameAt(at: Point, without: ReadonlySet<string> = new Set()): string | null {
    const isInside = (node: PlainNode): boolean =>
      without.has(node.id) ||
      (node.parentId !== null && isInside(this.#lookup(node.parentId) as PlainNode));
    const accepts = (it: PlainNode) => it.type === "frame" && !isInside(it);
    return nodeAt(at, this.#hits(), accepts)?.id ?? null;
  }

  #clear() {
    clearDrawing(this.editor);
    this.presence.send({ drag: null });
  }

  #hits(): Hits {
    const pageId = this.editor.getState().pageId ?? "";
    return { tree: this.session.view.tree(pageId), lookup: this.#lookup, zoom: this.zoom() };
  }

  #handleAt(at: Point) {
    const [node, ...others] = this.commands.selected();
    if (!node || others.length > 0 || this.session.readOnly() || !isFree(node, this.#lookup)) {
      return null;
    }
    const frame = selectionFrame([node], this.#lookup);
    return frame && handleAt(at, frame, this.zoom());
  }

  #select(at: Point, keys: Keys): Gesture {
    const { selection } = this.editor.getState();
    const [single] = this.commands.selected();
    if (single?.type === "connector" && selection.length === 1 && !this.session.readOnly()) {
      const end = this.#endAt(single, at);
      if (end) return this.#reconnect(single, end);
    }
    const handle = this.#handleAt(at);
    if (single && handle) {
      return handle === "rotate" ? this.#rotate(single) : this.#resize(single, handle);
    }

    const node = nodeAt(at, this.#hits());
    if (!node) return this.#marquee(at, keys.shift ? selection : []);
    if (keys.shift) {
      const rest = selection.filter((it) => it !== node.id);
      this.commands.select(rest.length < selection.length ? rest : [...selection, node.id]);
    } else if (!selection.includes(node.id)) this.commands.select([node.id]);
    return this.#moveSelection(at, node, keys.shift);
  }

  #marquee(start: Point, before: readonly string[]): Gesture {
    this.commands.select(before);
    return {
      move: (at) => {
        const box = boxAround([start, at]);
        if (Math.max(box.width, box.height) * this.zoom() < DRAG_PX) return;
        const found = nodesIn(box, this.#hits());
        this.editor.setState({
          outline: { kind: "marquee", box },
          selection: [...new Set([...before, ...found])],
        });
      },
      end: () => undefined,
    };
  }

  #moveSelection(start: Point, clicked: PlainNode, shift: boolean): Gesture {
    const all = new Map(this.#hits().tree.all.map((it) => [it.id, it]));
    const free = this.commands
      .selected()
      .filter((it) => isFree(it, this.#lookup))
      .map((it) => it.id);
    const ids = outermost(free, all);
    const nodes = ids.map((id) => all.get(id)).filter((it) => it !== undefined);
    const box = union(nodes.map((it) => pageBox(it, this.#lookup)).filter((it) => it !== null));
    const others = this.#boxesBeside(new Set(ids));
    let by: Point | null = null;

    const moveTo = (at: Point, keys: Keys) => {
      const raw = { x: Math.round(at.x - start.x), y: Math.round(at.y - start.y) };
      if (!by && Math.hypot(raw.x, raw.y) * this.zoom() < DRAG_PX) return;
      if (!box || this.session.readOnly()) return;
      if (keys.shift) raw[Math.abs(raw.x) > Math.abs(raw.y) ? "y" : "x"] = 0;
      const going = { ...box, x: box.x + raw.x, y: box.y + raw.y };
      // Control turns the pull towards other shapes off.
      const snapped = keys.ctrl
        ? { by: { x: 0, y: 0 }, guides: [] }
        : snap(going, others, this.zoom());
      by = { x: raw.x + snapped.by.x, y: raw.y + snapped.by.y };
      const distance = by;
      this.editor.setState({
        guides: snapped.guides,
        preview: new Map(nodes.map((it) => [it.id, moved(it, distance, this.#lookup)])),
        target: this.frameAt(at, new Set(ids)),
      });
      this.presence.send({ drag: { nodeIds: ids, dx: by.x, dy: by.y } });
    };
    return {
      move: moveTo,
      end: (at) => {
        if (by) this.commands.move(ids, by, this.frameAt(at, new Set(ids)));
        // A click on one of several is meant for that one.
        else if (!shift) this.commands.select([clicked.id]);
      },
    };
  }

  /** What a moving selection can line up with: what is on the page around it. */
  #boxesBeside(moving: ReadonlySet<string>): Box[] {
    const { tree, lookup } = this.#hits();
    const parents = new Set([...moving].map((id) => lookup(id)?.parentId ?? null));
    return tree.all
      .filter(
        (it) =>
          !moving.has(it.id) &&
          it.type !== "connector" &&
          (parents.has(it.parentId) || parents.has(it.id)) &&
          isShown(it, lookup),
      )
      .map((it) => pageBox(it, lookup))
      .filter((it) => it !== null);
  }

  #resize(node: PlainNode, handle: Corner | Side): Gesture {
    return this.#shape(node, (at, keys) =>
      resized(
        node,
        handle,
        { x: Math.round(at.x), y: Math.round(at.y) },
        { keepRatio: keys.shift, lookup: this.#lookup },
      ),
    );
  }

  #rotate(node: PlainNode): Gesture {
    return this.#shape(node, (at, keys) => ({
      rotation: turned(node, at, keys.shift, this.#lookup),
    }));
  }

  #shape(node: PlainNode, changed: (at: Point, keys: Keys) => NodeChanges): Gesture {
    let changes: NodeChanges | null = null;
    return {
      move: (at, keys) => {
        changes = changed(at, keys);
        this.editor.setState({ preview: new Map([[node.id, changes]]) });
      },
      end: () => {
        if (changes) this.commands.update([node.id], changes);
      },
    };
  }

  #draw(kind: "rect" | "ellipse" | "frame", start: Point): Gesture {
    const inFrame = this.frameAt(start);
    const boxTo = (at: Point, keys: Keys): Box => {
      let { x, y } = at;
      if (keys.shift) {
        const size = Math.max(Math.abs(x - start.x), Math.abs(y - start.y));
        x = start.x + (x < start.x ? -size : size);
        y = start.y + (y < start.y ? -size : size);
      }
      return rounded(boxAround([start, { x, y }]));
    };
    return {
      move: (at, keys) => this.editor.setState({ outline: { kind, box: boxTo(at, keys) } }),
      end: (at, keys) => {
        const isClick = Math.hypot(at.x - start.x, at.y - start.y) * this.zoom() < DRAG_PX;
        const box = isClick
          ? rounded({ ...start, width: CLICK_SIZE, height: CLICK_SIZE })
          : boxTo(at, keys);
        const style =
          kind === "frame"
            ? { fill: "#ffffff", stroke: "#cbd5e1", strokeWidth: 1 }
            : { fill: FILL, stroke: INK, strokeWidth: 1 };
        this.commands.create({ type: kind, ...box, style }, inFrame);
        this.editor.setState({ tool: "select" });
      },
    };
  }

  #write(): Gesture {
    return {
      move: () => undefined,
      end: (at) => {
        const id = this.commands.text(
          "",
          { x: Math.round(at.x), y: Math.round(at.y) },
          this.frameAt(at),
        );
        this.editor.setState({ tool: "select", editing: id });
      },
    };
  }

  /** Who can only look may comment too. */
  #comment(pageId: string): Gesture {
    return {
      move: () => undefined,
      end: (at) => {
        const anchor = anchorAt(at, nodeAt(at, this.#hits()), this.#lookup);
        this.editor.setState({
          tool: "select",
          panel: "comments",
          thread: null,
          draft: { pageId, anchor },
        });
      },
    };
  }

  #nodeFor(at: Point): PlainNode | null {
    return nodeAt(at, this.#hits(), (it) => it.type !== "connector");
  }

  /** On a node when there is one under the pointer, or else on that spot. */
  #endOf(at: Point): ConnectorEnd {
    const node = this.#nodeFor(at);
    if (node) return { nodeId: node.id, anchor: nearestAnchor(node, at, this.#lookup) };
    return { x: Math.round(at.x), y: Math.round(at.y) };
  }

  #showLine(from: ConnectorEnd, to: ConnectorEnd) {
    const fields: Record<string, unknown> = {
      type: "connector",
      pageId: "",
      x: 0,
      y: 0,
      width: 0,
      height: 0,
      from,
      to,
    };
    const line = readNode("", (field) => fields[field]);
    if (line?.type !== "connector") return;
    this.editor.setState({ line: connectorPath(line, this.#lookup) });
  }

  #connect(start: Point): Gesture {
    const from = this.#endOf(start);
    return {
      move: (at) => {
        const to = this.#endOf(at);
        this.#showLine(from, to);
        this.editor.setState({ target: "nodeId" in to ? to.nodeId : null });
      },
      end: (at) => {
        const to = this.#endOf(at);
        const isClick = Math.hypot(at.x - start.x, at.y - start.y) * this.zoom() < DRAG_PX;
        const isLoop = "nodeId" in from && "nodeId" in to && from.nodeId === to.nodeId;
        if (isClick || isLoop) return;
        const none = { x: 0, y: 0, width: 0, height: 0 };
        const style = { stroke: INK, strokeWidth: 2 };
        this.commands.create({ type: "connector", ...none, from, to, style }, null);
        this.editor.setState({ tool: "select" });
      },
    };
  }

  #endAt(node: PlainNode, at: Point): "from" | "to" | null {
    const path = node.type === "connector" ? connectorPath(node, this.#lookup) : null;
    const [first, last] = [path?.[0], path?.at(-1)];
    const near = (it: Point | undefined) =>
      it !== undefined && Math.hypot(it.x - at.x, it.y - at.y) * this.zoom() <= 8;
    return near(first) ? "from" : near(last) ? "to" : null;
  }

  #reconnect(node: Extract<PlainNode, { type: "connector" }>, which: "from" | "to"): Gesture {
    let end: ConnectorEnd | null = null;
    return {
      move: (at) => {
        end = this.#endOf(at);
        this.editor.setState({
          preview: new Map([[node.id, { [which]: end }]]),
          target: "nodeId" in end ? end.nodeId : null,
        });
      },
      end: () => {
        const other = node[which === "from" ? "to" : "from"];
        const isLoop = end && "nodeId" in end && "nodeId" in other && end.nodeId === other.nodeId;
        if (end && !isLoop) this.commands.update([node.id], { [which]: end });
      },
    };
  }
}

const rounded = ({ x, y, width, height }: Box): Box => ({
  x: Math.round(x),
  y: Math.round(y),
  width: Math.max(Math.round(width), 1),
  height: Math.max(Math.round(height), 1),
});
