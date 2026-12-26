import {
  apply,
  type Box,
  boxAround,
  cornersOf,
  type Lookup,
  pageMatrix,
  pageRotation,
  type Point,
  rotate,
} from "./geometry.js";
import type { ConnectorEnd, ConnectorNode } from "./schema.js";

export type Anchor = "top" | "right" | "bottom" | "left" | "center";

/** Where each anchor is, as a part of the width and the height, and which way a line leaves. */
export const ANCHOR_PLACES: Record<Anchor, { at: Point; way: Point }> = {
  top: { at: { x: 0.5, y: 0 }, way: { x: 0, y: -1 } },
  right: { at: { x: 1, y: 0.5 }, way: { x: 1, y: 0 } },
  bottom: { at: { x: 0.5, y: 1 }, way: { x: 0, y: 1 } },
  left: { at: { x: 0, y: 0.5 }, way: { x: -1, y: 0 } },
  center: { at: { x: 0.5, y: 0.5 }, way: { x: 0, y: 0 } },
};

interface Place {
  at: Point;
  /** One of the four directions, or null for any. */
  way: Point | null;
  box: Box | null;
}

/** How far a line goes straight on before it turns. */
const STUB = 20;
const BEND = 40;
const BLOCKED = 100_000;

/** The corners of the line, on the page. Null when a node it hangs on is gone. */
export function connectorPath(connector: ConnectorNode, lookup: Lookup): Point[] | null {
  const from = placeOf(connector.from, lookup);
  const to = placeOf(connector.to, lookup);
  return from && to && route(from, to);
}

function placeOf(end: ConnectorEnd, lookup: Lookup): Place | null {
  if (!("nodeId" in end)) return { at: { x: end.x, y: end.y }, way: null, box: null };
  const node = lookup(end.nodeId);
  if (!node || node.type === "connector") return null;
  const matrix = pageMatrix(node, lookup);
  const { at, way } = ANCHOR_PLACES[end.anchor];
  const turned = rotate(way, pageRotation(node, lookup));
  const sideways = Math.abs(turned.x) >= Math.abs(turned.y);
  return {
    at: apply(matrix, { x: at.x * node.width, y: at.y * node.height }),
    way:
      end.anchor === "center"
        ? null
        : sideways
          ? { x: Math.sign(turned.x), y: 0 }
          : { x: 0, y: Math.sign(turned.y) },
    box: end.anchor === "center" ? null : boxAround(cornersOf(matrix, node)),
  };
}

/** Tries the handful of shapes that a person would draw, and takes the best one. */
function route(from: Place, to: Place): Point[] {
  const a = leave(from);
  const b = leave(to);
  const boxes = [from.box, to.box].filter((it) => it !== null);
  const xs = [(a.x + b.x) / 2];
  const ys = [(a.y + b.y) / 2];
  if (boxes.length > 0) {
    xs.push(Math.min(...boxes.map((it) => it.x)) - STUB);
    xs.push(Math.max(...boxes.map((it) => it.x + it.width)) + STUB);
    ys.push(Math.min(...boxes.map((it) => it.y)) - STUB);
    ys.push(Math.max(...boxes.map((it) => it.y + it.height)) + STUB);
  }
  const between: Point[][] = [
    [{ x: b.x, y: a.y }],
    [{ x: a.x, y: b.y }],
    ...xs.map((x) => [
      { x, y: a.y },
      { x, y: b.y },
    ]),
    ...ys.map((y) => [
      { x: a.x, y },
      { x: b.x, y },
    ]),
  ];
  let best: Point[] = [];
  let lowest = Infinity;
  for (const middle of between) {
    const path = [from.at, a, ...middle, b, to.at];
    const cost = costOf(path, boxes);
    if (cost < lowest) {
      lowest = cost;
      best = path;
    }
  }
  return straightened(best);
}

const leave = ({ at, way }: Place): Point =>
  way ? { x: at.x + way.x * STUB, y: at.y + way.y * STUB } : at;

function costOf(path: Point[], boxes: Box[]): number {
  let cost = 0;
  let before: Point | null = null;
  for (let i = 1; i < path.length; i++) {
    const [p, q] = [path[i - 1], path[i]] as [Point, Point];
    const length = Math.abs(q.x - p.x) + Math.abs(q.y - p.y);
    if (length === 0) continue;
    const way = { x: Math.sign(q.x - p.x), y: Math.sign(q.y - p.y) };
    cost += length;
    if (before && (before.x !== way.x || before.y !== way.y)) {
      cost += before.x === -way.x && before.y === -way.y ? BLOCKED : BEND;
    }
    cost += BLOCKED * boxes.filter((it) => crosses(p, q, it)).length;
    before = way;
  }
  return cost;
}

/** Whether a line that goes straight across or down runs through the inside of a box. */
function crosses(p: Point, q: Point, box: Box): boolean {
  const edge = 0.5; // running along the side is fine
  return (
    Math.max(p.x, q.x) > box.x + edge &&
    Math.min(p.x, q.x) < box.x + box.width - edge &&
    Math.max(p.y, q.y) > box.y + edge &&
    Math.min(p.y, q.y) < box.y + box.height - edge
  );
}

function straightened(path: Point[]): Point[] {
  const kept: Point[] = [];
  for (const point of path) {
    const last = kept.at(-1);
    if (last && last.x === point.x && last.y === point.y) continue;
    const previous = kept.at(-2);
    if (
      last &&
      previous &&
      ((previous.x === last.x && last.x === point.x) ||
        (previous.y === last.y && last.y === point.y))
    ) {
      kept.pop();
    }
    kept.push(point);
  }
  return kept;
}
