import {
  apply,
  invert,
  type Lookup,
  pageMatrix,
  type PlainNode,
  type Point,
} from "@collab/canvas-model";
import type { CommentPlace } from "../editorState";

const between = (value: number, max: number) => Math.min(Math.max(value, 0), max);

/** A line has no inside to follow, so a comment on one stays on that spot of the page. */
export function anchorAt(
  at: Point,
  node: PlainNode | null,
  lookup: Lookup,
): CommentPlace["anchor"] {
  if (!node || node.type === "connector") return { x: Math.round(at.x), y: Math.round(at.y) };
  const { x, y } = apply(invert(pageMatrix(node, lookup)), at);
  return { nodeId: node.id, x: Math.round(x), y: Math.round(y) };
}

/** Where a comment is on the page now. Null when what it was about is gone from that page. */
export function placeOf({ pageId, anchor }: CommentPlace, lookup: Lookup): Point | null {
  const { nodeId, x, y } = anchor;
  if (!nodeId) return { x, y };
  const node = lookup(nodeId);
  if (!node || node.pageId !== pageId) return null;
  // The node may be smaller by now.
  return apply(pageMatrix(node, lookup), {
    x: between(x, node.width),
    y: between(y, node.height),
  });
}
