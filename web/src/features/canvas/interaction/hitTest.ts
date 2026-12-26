import {
  ancestors,
  ANCHOR_PLACES,
  type Anchor,
  apply,
  type Box,
  boxAround,
  connectorPath,
  cornersOf,
  invert,
  type Lookup,
  overlaps,
  pageMatrix,
  type PlainNode,
  type Point,
  type Tree,
} from "@collab/canvas-model";

export interface Hits {
  tree: Tree<PlainNode>;
  lookup: Lookup;
  zoom: number;
}

/** How close is close enough, in pixels on the screen. */
const NEAR_PX = 6;

/** A frame that is hidden or locked goes for what is in it, too. */
const chainOf = (node: PlainNode, lookup: Lookup) => [node, ...ancestors(node, lookup)];
export const isShown = (node: PlainNode, lookup: Lookup) =>
  chainOf(node, lookup).every((it) => it.visible);
export const isFree = (node: PlainNode, lookup: Lookup) =>
  chainOf(node, lookup).every((it) => it.visible && !it.locked);

/** The node in front at a point of the page, of those that can be chosen on the canvas. */
export function nodeAt(
  at: Point,
  { tree, lookup, zoom }: Hits,
  accepts: (node: PlainNode) => boolean = () => true,
): PlainNode | null {
  return (
    tree.all.findLast(
      (it) =>
        accepts(it) &&
        isFree(it, lookup) &&
        isIn(it, at, lookup, zoom) &&
        ancestors(it, lookup).every(
          (frame) => frame.type !== "frame" || !frame.clipContent || isIn(frame, at, lookup, zoom),
        ),
    ) ?? null
  );
}

function isIn(node: PlainNode, at: Point, lookup: Lookup, zoom: number): boolean {
  if (node.type === "connector") {
    const path = connectorPath(node, lookup) ?? [];
    return path.some((p, i) => {
      const q = path[i + 1];
      return q !== undefined && distance(at, p, q) <= NEAR_PX / zoom;
    });
  }
  const { x, y } = apply(invert(pageMatrix(node, lookup)), at);
  const { width, height } = node;
  if (node.type === "ellipse") {
    if (width === 0 || height === 0) return false;
    return ((2 * x) / width - 1) ** 2 + ((2 * y) / height - 1) ** 2 <= 1;
  }
  return x >= 0 && y >= 0 && x <= width && y <= height;
}

function distance({ x, y }: Point, p: Point, q: Point): number {
  const length = (q.x - p.x) ** 2 + (q.y - p.y) ** 2;
  const along = length === 0 ? 0 : ((x - p.x) * (q.x - p.x) + (y - p.y) * (q.y - p.y)) / length;
  const part = Math.min(Math.max(along, 0), 1);
  return Math.hypot(x - p.x - part * (q.x - p.x), y - p.y - part * (q.y - p.y));
}

/** The upright box around a node on the page. Null for a line that hangs on nothing. */
export function pageBox(node: PlainNode, lookup: Lookup): Box | null {
  if (node.type === "connector") {
    const path = connectorPath(node, lookup);
    return path && boxAround(path);
  }
  return boxAround(cornersOf(pageMatrix(node, lookup), node));
}

/** What a marquee touches. A frame has to be in it as a whole, or one could not select inside it. */
export function nodesIn(box: Box, { tree, lookup }: Hits): string[] {
  const touched = tree.all.filter((node) => {
    const own = pageBox(node, lookup);
    if (!own || !isFree(node, lookup) || !overlaps(own, box)) return false;
    // Not where a frame cuts it off.
    const isCutOff = ancestors(node, lookup).some((frame) => {
      const around = frame.type === "frame" && frame.clipContent && pageBox(frame, lookup);
      return around && !overlaps(around, box);
    });
    if (isCutOff) return false;
    return (
      node.type !== "frame" ||
      (own.x >= box.x &&
        own.y >= box.y &&
        own.x + own.width <= box.x + box.width &&
        own.y + own.height <= box.y + box.height)
    );
  });
  const ids = new Set(touched.map((it) => it.id));
  return touched
    .filter((it) => !ancestors(it, lookup).some((frame) => ids.has(frame.id)))
    .map((it) => it.id);
}

export function anchorPoint(node: PlainNode, anchor: Anchor, lookup: Lookup): Point {
  const { at } = ANCHOR_PLACES[anchor];
  return apply(pageMatrix(node, lookup), { x: at.x * node.width, y: at.y * node.height });
}

export function nearestAnchor(node: PlainNode, at: Point, lookup: Lookup): Anchor {
  const anchors = Object.keys(ANCHOR_PLACES) as Anchor[];
  const far = (anchor: Anchor) => {
    const point = anchorPoint(node, anchor, lookup);
    return Math.hypot(point.x - at.x, point.y - at.y);
  };
  return anchors.reduce((best, it) => (far(it) < far(best) ? it : best));
}
