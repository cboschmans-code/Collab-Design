import type { PlainNode } from "./read.js";

export interface Point {
  x: number;
  y: number;
}

export interface Box extends Point {
  width: number;
  height: number;
}

/** Maps (x, y) to (ax + cy + e, bx + dy + f). */
export type Matrix = readonly [a: number, b: number, c: number, d: number, e: number, f: number];

export type Lookup = (id: string) => PlainNode | undefined;

export const IDENTITY: Matrix = [1, 0, 0, 1, 0, 0];

export const apply = ([a, b, c, d, e, f]: Matrix, { x, y }: Point): Point => ({
  x: a * x + c * y + e,
  y: b * x + d * y + f,
});

/** First `inner`, then `outer`. */
export function multiply(outer: Matrix, inner: Matrix): Matrix {
  const [a, b, c, d, e, f] = outer;
  const [g, h, i, j, k, l] = inner;
  return [
    a * g + c * h,
    b * g + d * h,
    a * i + c * j,
    b * i + d * j,
    a * k + c * l + e,
    b * k + d * l + f,
  ];
}

/** Only for matrices that move and rotate, which all of ours do. */
export function invert([a, b, c, d, e, f]: Matrix): Matrix {
  return [a, c, b, d, -(a * e + b * f), -(c * e + d * f)];
}

export function rotate({ x, y }: Point, degrees: number): Point {
  const angle = (degrees * Math.PI) / 180;
  const cos = Math.cos(angle);
  const sin = Math.sin(angle);
  return { x: x * cos - y * sin, y: x * sin + y * cos };
}

/** From inside the node to what holds it. A node turns around its centre. */
export function localMatrix({ x, y, width, height, rotation }: PlainNode): Matrix {
  if (rotation === 0) return [1, 0, 0, 1, x, y];
  const across = rotate({ x: 1, y: 0 }, rotation);
  const corner = rotate({ x: -width / 2, y: -height / 2 }, rotation);
  const e = x + width / 2 + corner.x;
  const f = y + height / 2 + corner.y;
  return [across.x, across.y, -across.y, across.x, e, f];
}

/** The frames around a node, from the inside out. Stops when they go round in a circle. */
export function ancestors(node: PlainNode, lookup: Lookup): PlainNode[] {
  const found: PlainNode[] = [];
  let parent = node.parentId === null ? undefined : lookup(node.parentId);
  while (parent && parent !== node && !found.includes(parent)) {
    if (parent.pageId !== node.pageId) break;
    found.push(parent);
    parent = parent.parentId === null ? undefined : lookup(parent.parentId);
  }
  // In a circle nobody is on top, so a node in one counts as being on the page itself.
  return parent === node ? [] : found;
}

/** From inside the node to the page. */
export function pageMatrix(node: PlainNode, lookup: Lookup): Matrix {
  return ancestors(node, lookup).reduce<Matrix>(
    (inner, frame) => multiply(localMatrix(frame), inner),
    localMatrix(node),
  );
}

/** How far a node is turned on the page, with its frames. */
export const pageRotation = (node: PlainNode, lookup: Lookup): number =>
  ancestors(node, lookup).reduce((sum, it) => sum + it.rotation, node.rotation);

export function cornersOf(matrix: Matrix, { width, height }: { width: number; height: number }) {
  return [
    apply(matrix, { x: 0, y: 0 }),
    apply(matrix, { x: width, y: 0 }),
    apply(matrix, { x: width, y: height }),
    apply(matrix, { x: 0, y: height }),
  ];
}

export function boxAround(points: readonly Point[]): Box {
  const xs = points.map((it) => it.x);
  const ys = points.map((it) => it.y);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  return { x, y, width: Math.max(...xs) - x, height: Math.max(...ys) - y };
}

/** The smallest upright box around some boxes. Null for none. */
export function union(boxes: readonly Box[]): Box | null {
  if (boxes.length === 0) return null;
  return boxAround(
    boxes.flatMap((it) => [
      { x: it.x, y: it.y },
      { x: it.x + it.width, y: it.y + it.height },
    ]),
  );
}

export const overlaps = (a: Box, b: Box) =>
  a.x <= b.x + b.width && b.x <= a.x + a.width && a.y <= b.y + b.height && b.y <= a.y + a.height;

export const contains = (outer: Box, inner: Box) =>
  outer.x <= inner.x &&
  outer.y <= inner.y &&
  outer.x + outer.width >= inner.x + inner.width &&
  outer.y + outer.height >= inner.y + inner.height;
