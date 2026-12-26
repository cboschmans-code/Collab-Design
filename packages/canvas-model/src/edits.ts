import { generateNKeysBetween } from "fractional-indexing";
import { nanoid } from "nanoid";
import * as Y from "yjs";
import { canvasRoots, LOCAL_ORIGIN } from "./document.js";
import {
  ancestors,
  apply,
  invert,
  IDENTITY,
  type Lookup,
  type Matrix,
  pageMatrix,
  pageRotation,
  type Point,
  rotate,
} from "./geometry.js";
import {
  DEFAULT_BACKGROUND,
  getterOf,
  type PlainNode,
  type PlainPage,
  readNode,
  readPage,
} from "./read.js";
import type { ConnectorEnd, NodeStyle, NodeType } from "./schema.js";
import { buildTree } from "./tree.js";

/** The page of a new document. The same for everyone, or two people who open it would each add one. */
export const FIRST_PAGE = "page-1";

type FieldsOf<T extends NodeType> = Omit<Extract<PlainNode, { type: T }>, "id" | "type">;
type Fields = FieldsOf<"text"> & FieldsOf<"image"> & FieldsOf<"frame"> & FieldsOf<"connector">;

/** What can be changed about a node. A style is merged into the current one; null takes a part out. */
export type NodeChanges = Partial<Omit<Fields, "style" | "z" | "pageId" | "parentId">> & {
  style?: { [K in keyof NodeStyle]?: NodeStyle[K] | null };
};

/** A node to create. What is left out gets a default. */
export type NewNode = {
  type: NodeType;
  pageId: string;
  x: number;
  y: number;
  width: number;
  height: number;
} & Partial<Omit<Fields, "z">>;

const newId = () => nanoid(12);
const edit = <T>(doc: Y.Doc, change: () => T): T => doc.transact(change, LOCAL_ORIGIN);

/** All nodes that can be drawn, by id, each in the frame where everyone sees it. */
export function readNodes(doc: Y.Doc): Map<string, PlainNode> {
  const byPage = new Map<string, PlainNode[]>();
  for (const [id, value] of canvasRoots(doc).nodes) {
    const get = getterOf(value);
    const node = get && readNode(id, get);
    if (!node) continue;
    const siblings = byPage.get(node.pageId);
    if (siblings) siblings.push(node);
    else byPage.set(node.pageId, [node]);
  }
  const found = new Map<string, PlainNode>();
  for (const nodes of byPage.values()) {
    const { all, parents } = buildTree(nodes);
    for (const it of all) found.set(it.id, { ...it, parentId: parents.get(it.id) ?? null });
  }
  return found;
}

/** The pages in order. One that is in the order twice, or not at all, is still there once. */
export function readPages(doc: Y.Doc): PlainPage[] {
  const { pageOrder, pages } = canvasRoots(doc);
  const ids = new Set<string>([...pageOrder, ...[...pages.keys()].sort()]);
  return [...ids].map((id) => readPage(id, pages.get(id))).filter((it) => it !== null);
}

/** Gives a new document its first page. Not something to undo. */
export function ensurePage(doc: Y.Doc): void {
  if (readPages(doc).length > 0) return;
  doc.transact(() => putPage(doc, FIRST_PAGE, "Page 1"));
}

export function addPage(doc: Y.Doc, name: string): string {
  const id = newId();
  edit(doc, () => putPage(doc, id, name));
  return id;
}

function putPage(doc: Y.Doc, id: string, name: string) {
  const { pages, pageOrder } = canvasRoots(doc);
  pages.set(id, new Y.Map(Object.entries({ id, name, background: DEFAULT_BACKGROUND })));
  pageOrder.push([id]);
}

export function updatePage(
  doc: Y.Doc,
  id: string,
  changes: Partial<Pick<PlainPage, "name" | "background">>,
): void {
  const page = canvasRoots(doc).pages.get(id);
  if (page) edit(doc, () => setAll(page, changes));
}

/** With everything on it. Does nothing for the last page. */
export function deletePage(doc: Y.Doc, id: string): void {
  if (readPages(doc).length < 2) return;
  const { pages, pageOrder, nodes } = canvasRoots(doc);
  edit(doc, () => {
    for (const [nodeId, node] of [...nodes]) {
      if (getterOf(node)?.("pageId") === id) nodes.delete(nodeId);
    }
    for (let i = pageOrder.length - 1; i >= 0; i--) {
      if (pageOrder.get(i) === id) pageOrder.delete(i);
    }
    pages.delete(id);
  });
}

/**
 * Makes the pages and nodes the same as those of another document, such as an older version of this
 * one. The ids stay, so links and comments still find their node. What is the same already is left
 * alone: that keeps the document small, and spares who is typing there.
 */
export function replaceContent(doc: Y.Doc, source: Y.Doc): void {
  const to = canvasRoots(doc);
  const from = canvasRoots(source);
  const wanted = readPages(source);
  const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b);
  const nodeIn = (roots: typeof to, id: string) => {
    const get = getterOf(roots.nodes.get(id));
    return get && readNode(id, get);
  };
  edit(doc, () => {
    for (const id of [...to.nodes.keys()]) if (!nodeIn(from, id)) to.nodes.delete(id);
    for (const id of from.nodes.keys()) {
      const node = nodeIn(from, id);
      if (node && !same(node, nodeIn(to, id))) insert(doc, id, node);
    }
    const ids = wanted.map((it) => it.id);
    for (const id of [...to.pages.keys()]) if (!ids.includes(id)) to.pages.delete(id);
    for (const page of wanted) {
      if (!same(page, readPage(page.id, to.pages.get(page.id)))) {
        to.pages.set(page.id, new Y.Map(Object.entries(page)));
      }
    }
    if (!same(to.pageOrder.toJSON(), ids)) {
      to.pageOrder.delete(0, to.pageOrder.length);
      to.pageOrder.push(ids);
    }
  });
}

export function createNode(doc: Y.Doc, node: NewNode): string {
  const id = newId();
  edit(doc, () => {
    insert(doc, id, node);
    arrange(doc, [id], "front");
  });
  return id;
}

/** Writes a node with all its fields. Its place in the stack comes afterwards. */
function insert(doc: Y.Doc, id: string, node: object) {
  const plain = readNode(id, getterOf(node) ?? (() => undefined));
  if (!plain) throw new Error("Not a node");
  const { style, ...fields } = plain;
  const values = Object.entries<unknown>({ ...fields, style: new Y.Map(Object.entries(style)) });
  const map = new Y.Map(values);
  if (plain.type === "text") map.set("text", new Y.Text(plain.text));
  canvasRoots(doc).nodes.set(id, map);
}

export function updateNodes(doc: Y.Doc, changes: ReadonlyMap<string, NodeChanges>): void {
  const { nodes } = canvasRoots(doc);
  edit(doc, () => {
    for (const [id, { style, text, ...fields }] of changes) {
      const node = nodes.get(id);
      if (!(node instanceof Y.Map)) continue;
      setAll(node, fields);
      if (text !== undefined) setText(doc, id, text);
      if (style) {
        const current: unknown = node.get("style");
        if (current instanceof Y.Map) setAll(current, style);
        else {
          const map = new Y.Map<unknown>();
          node.set("style", map);
          setAll(map, { ...(current as object | undefined), ...style });
        }
      }
    }
  });
}

/** Only what differs: everything that is written goes to everyone, and stays in the history. */
function setAll(map: Y.Map<unknown>, values: object) {
  for (const [key, value] of Object.entries(values) as [string, unknown][]) {
    if (value === null || value === undefined) {
      if (map.has(key)) map.delete(key);
    } else if (map.get(key) !== value) map.set(key, value);
  }
}

/** The nodes without those that are in a frame that is chosen too. */
export function outermost(ids: Iterable<string>, nodes: ReadonlyMap<string, PlainNode>): string[] {
  const chosen = new Set(ids);
  const lookup: Lookup = (id) => nodes.get(id);
  return [...chosen].filter((id) => {
    const node = nodes.get(id);
    return node && !ancestors(node, lookup).some((it) => chosen.has(it.id));
  });
}

/** Where a node goes when it moves by a distance on the page. */
export function moved(node: PlainNode, by: Point, lookup: Lookup): NodeChanges {
  if (node.type === "connector") {
    // An end that hangs on a node only moves with that.
    const shift = (end: ConnectorEnd) =>
      "nodeId" in end ? end : { x: end.x + by.x, y: end.y + by.y };
    return { from: shift(node.from), to: shift(node.to) };
  }
  const { x, y } = rotate(by, node.rotation - pageRotation(node, lookup));
  return { x: node.x + x, y: node.y + y };
}

export function moveNodes(doc: Y.Doc, ids: Iterable<string>, by: Point): void {
  const nodes = readNodes(doc);
  const lookup: Lookup = (id) => nodes.get(id);
  updateNodes(
    doc,
    new Map(outermost(ids, nodes).map((id) => [id, moved(nodes.get(id) as PlainNode, by, lookup)])),
  );
}

/** Puts nodes in a frame, or on the page itself for null. They stay where they are to the eye. */
export function setParent(doc: Y.Doc, ids: Iterable<string>, parentId: string | null): void {
  const nodes = readNodes(doc);
  const lookup: Lookup = (id) => nodes.get(id);
  const parent = parentId === null ? undefined : nodes.get(parentId);
  if (parentId !== null && parent?.type !== "frame") return;
  const around = parent ? [parent, ...ancestors(parent, lookup)] : [];
  const inside = parent ? invert(pageMatrix(parent, lookup)) : IDENTITY;
  const turned = parent ? pageRotation(parent, lookup) : 0;

  const going = outermost(ids, nodes).filter((id) => {
    const node = nodes.get(id) as PlainNode;
    return (
      node.parentId !== parentId &&
      node.type !== "connector" &&
      !around.includes(node) &&
      (!parent || parent.pageId === node.pageId)
    );
  });
  if (going.length === 0) return;
  edit(doc, () => {
    for (const id of going) {
      const node = nodes.get(id) as PlainNode;
      const placed = placedIn(node, inside, turned, lookup);
      const map = canvasRoots(doc).nodes.get(id);
      if (!map) continue;
      setAll(map, placed);
      map.set("parentId", parentId);
    }
    arrange(doc, going, "front");
  });
}

function placedIn(node: PlainNode, inside: Matrix, turned: number, lookup: Lookup) {
  const middle = { x: node.width / 2, y: node.height / 2 };
  const centre = apply(inside, apply(pageMatrix(node, lookup), middle));
  return {
    x: centre.x - middle.x,
    y: centre.y - middle.y,
    rotation: pageRotation(node, lookup) - turned,
  };
}

/** With what is in them, and the connectors that hang on any of it. */
export function deleteNodes(doc: Y.Doc, ids: Iterable<string>): void {
  const nodes = readNodes(doc);
  const lookup: Lookup = (id) => nodes.get(id);
  const chosen = new Set(ids);
  const gone = new Set<string>();
  for (const node of nodes.values()) {
    if ([node, ...ancestors(node, lookup)].some((it) => chosen.has(it.id))) gone.add(node.id);
  }
  for (const node of nodes.values()) {
    if (node.type !== "connector") continue;
    if ([node.from, node.to].some((it) => "nodeId" in it && gone.has(it.nodeId))) gone.add(node.id);
  }
  edit(doc, () => gone.forEach((id) => canvasRoots(doc).nodes.delete(id)));
}

export type Arrangement = "front" | "back" | "forward" | "backward";

/** Changes the stacking order among what is in the same frame. Those that move keep their own order. */
export function arrange(doc: Y.Doc, ids: Iterable<string>, how: Arrangement): void {
  const nodes = readNodes(doc);
  const byParent = new Map<string, Set<string>>();
  for (const id of ids) {
    const node = nodes.get(id);
    if (!node) continue;
    const key = JSON.stringify([node.pageId, node.parentId]);
    byParent.set(key, (byParent.get(key) ?? new Set()).add(id));
  }
  edit(doc, () => {
    for (const chosen of byParent.values()) {
      const [first] = chosen;
      const like = nodes.get(first ?? "") as PlainNode;
      const siblings = [...nodes.values()].filter(
        (it) => it.pageId === like.pageId && it.parentId === like.parentId,
      );
      const order = buildTree(siblings.map((it) => ({ ...it, parentId: null }))).all;
      restack(doc, order, chosen, how);
    }
  });
}

function restack(
  doc: Y.Doc,
  order: readonly PlainNode[],
  chosen: ReadonlySet<string>,
  how: Arrangement,
) {
  const moving = order.filter((it) => chosen.has(it.id));
  const others = order.filter((it) => !chosen.has(it.id));
  const isChosen = (it: PlainNode) => chosen.has(it.id);
  // How many of the others end up below.
  let below = 0;
  if (how === "front") below = others.length;
  if (how === "forward") {
    const top = order.findLastIndex(isChosen);
    below = Math.min(order.slice(0, top).filter((it) => !isChosen(it)).length + 1, others.length);
  }
  if (how === "backward") {
    below = Math.max(order.findIndex(isChosen) - 1, 0);
  }
  const { nodes } = canvasRoots(doc);
  const put = (list: readonly PlainNode[], keys: string[]) =>
    list.forEach((it, i) => nodes.get(it.id)?.set("z", keys[i]));
  try {
    const keys = generateNKeysBetween(
      others[below - 1]?.z ?? null,
      others[below]?.z ?? null,
      moving.length,
    );
    put(moving, keys);
  } catch {
    // Two people got the same place at the same moment, or a place is nonsense. Number them all again.
    const all = [...others.slice(0, below), ...moving, ...others.slice(below)];
    put(all, generateNKeysBetween(null, null, all.length));
  }
}

/** Replaces only the part that differs, so that what others type elsewhere in the text survives. */
export function setText(doc: Y.Doc, id: string, value: string): void {
  const text = textOf(doc, id);
  if (!text) return;
  const before = text.toJSON();
  if (before === value) return;
  const { start, removed, added } = textChange(before, value);
  edit(doc, () => {
    if (removed > 0) text.delete(start, removed);
    if (added) text.insert(start, added);
  });
}

export function textOf(doc: Y.Doc, id: string): Y.Text | null {
  const node = canvasRoots(doc).nodes.get(id);
  const text: unknown = node instanceof Y.Map ? node.get("text") : null;
  return text instanceof Y.Text ? text : null;
}

export function textChange(before: string, after: string) {
  const shortest = Math.min(before.length, after.length);
  let start = 0;
  while (start < shortest && before[start] === after[start]) start++;
  let end = 0;
  while (end < shortest - start && before.at(-1 - end) === after.at(-1 - end)) end++;
  // Never between the two halves of an emoji.
  if (isHigh(before.charCodeAt(start - 1))) start--;
  if (end > 0 && isLow(before.charCodeAt(before.length - end))) end--;
  return {
    start,
    removed: before.length - end - start,
    added: after.slice(start, after.length - end),
  };
}

const isHigh = (code: number) => code >= 0xd800 && code < 0xdc00;
const isLow = (code: number) => code >= 0xdc00 && code < 0xe000;

/** Nodes on their way to somewhere else, such as the clipboard. Outer ones are placed on the page. */
export interface NodeCopies {
  documentId: string;
  nodes: PlainNode[];
}

export function copyNodes(doc: Y.Doc, documentId: string, ids: Iterable<string>): NodeCopies {
  const nodes = readNodes(doc);
  const lookup: Lookup = (id) => nodes.get(id);
  const outer = new Set(outermost(ids, nodes));
  const taken = new Set<string>();
  for (const node of nodes.values()) {
    if ([node, ...ancestors(node, lookup)].some((it) => outer.has(it.id))) taken.add(node.id);
  }
  const pages = new Set([...outer].map((id) => nodes.get(id)?.pageId));
  const ordered = [...pages].flatMap(
    (page) => buildTree([...nodes.values()].filter((it) => it.pageId === page)).all,
  );
  const loose = (end: ConnectorEnd): ConnectorEnd => {
    if (!("nodeId" in end) || taken.has(end.nodeId)) return end;
    const node = nodes.get(end.nodeId);
    if (!node) return { x: 0, y: 0 };
    return apply(pageMatrix(node, lookup), { x: node.width / 2, y: node.height / 2 });
  };
  const copies = ordered
    .filter((it) => taken.has(it.id))
    .map((it): PlainNode => {
      const placed = outer.has(it.id) ? placedIn(it, IDENTITY, 0, lookup) : {};
      const copy = { ...it, ...placed, parentId: outer.has(it.id) ? null : it.parentId };
      return copy.type === "connector"
        ? { ...copy, from: loose(copy.from), to: loose(copy.to) }
        : copy;
    });
  return { documentId, nodes: copies };
}

/** Reads copies from the clipboard, where anyone can have put anything. */
export function readCopies(value: unknown): NodeCopies | null {
  const get = getterOf(value);
  const documentId = get?.("documentId");
  const nodes = get?.("nodes");
  if (typeof documentId !== "string" || !Array.isArray(nodes)) return null;
  const read = nodes.flatMap((it: unknown) => {
    const field = getterOf(it);
    const id = field?.("id");
    const node = field && typeof id === "string" ? readNode(id, field) : null;
    return node ? [node] : [];
  });
  return read.length > 0 ? { documentId, nodes: read } : null;
}

/** Adds copies with new ids, and returns the ids of the outer ones. */
export function pasteNodes(
  doc: Y.Doc,
  { nodes }: NodeCopies,
  { pageId, by }: { pageId: string; by: Point },
): string[] {
  const ids = new Map(nodes.map((it) => [it.id, newId()]));
  const outer: string[] = [];
  edit(doc, () => {
    for (const node of nodes) {
      const id = ids.get(node.id) as string;
      const parentId = ids.get(node.parentId ?? "") ?? null;
      const end = (it: ConnectorEnd): ConnectorEnd => {
        if (!("nodeId" in it)) return { x: it.x + by.x, y: it.y + by.y };
        return { ...it, nodeId: ids.get(it.nodeId) ?? "" };
      };
      const shift = parentId === null ? by : { x: 0, y: 0 };
      const copy = { ...node, pageId, parentId, x: node.x + shift.x, y: node.y + shift.y };
      insert(
        doc,
        id,
        copy.type === "connector" ? { ...copy, from: end(copy.from), to: end(copy.to) } : copy,
      );
      if (parentId === null) outer.push(id);
    }
    arrange(doc, outer, "front");
  });
  return outer;
}
