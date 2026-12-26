import {
  apply,
  type Box,
  invert,
  type Lookup,
  type Matrix,
  pageMatrix,
  type PlainNode,
  type Point,
  rotate,
  union,
} from "@collab/canvas-model";
import { pageBox } from "./hitTest";

export type Corner = "nw" | "ne" | "se" | "sw";
export type Side = "n" | "e" | "s" | "w";
export type Handle = Corner | Side | "rotate";

/** What is around the selection: turned along with a single node, upright around several. */
export interface Frame {
  matrix: Matrix;
  width: number;
  height: number;
  /** Several nodes can be moved together, but not resized or turned. */
  handles: readonly Handle[];
}

const WAYS: Record<Corner | Side, Point> = {
  nw: { x: -1, y: -1 },
  n: { x: 0, y: -1 },
  ne: { x: 1, y: -1 },
  e: { x: 1, y: 0 },
  se: { x: 1, y: 1 },
  s: { x: 0, y: 1 },
  sw: { x: -1, y: 1 },
  w: { x: -1, y: 0 },
};
const ALL: readonly Handle[] = ["n", "e", "s", "w", "nw", "ne", "se", "sw", "rotate"];
const ROTATE_PX = 24;
const NEAR_PX = 8;

export function selectionFrame(selected: readonly PlainNode[], lookup: Lookup): Frame | null {
  const [first] = selected;
  if (first && selected.length === 1 && first.type !== "connector") {
    const { width, height } = first;
    return { matrix: pageMatrix(first, lookup), width, height, handles: ALL };
  }
  const box = union(selected.map((it) => pageBox(it, lookup)).filter((it) => it !== null));
  if (!box) return null;
  return {
    matrix: [1, 0, 0, 1, box.x, box.y],
    width: box.width,
    height: box.height,
    handles: [],
  };
}

export function handlePoint({ matrix, width, height }: Frame, handle: Handle, zoom: number): Point {
  if (handle === "rotate") return apply(matrix, { x: width / 2, y: -ROTATE_PX / zoom });
  const way = WAYS[handle];
  return apply(matrix, { x: ((way.x + 1) / 2) * width, y: ((way.y + 1) / 2) * height });
}

export function handleAt(at: Point, frame: Frame, zoom: number): Handle | null {
  const near = (handle: Handle) => {
    const point = handlePoint(frame, handle, zoom);
    return Math.max(Math.abs(point.x - at.x), Math.abs(point.y - at.y)) <= NEAR_PX / zoom;
  };
  // The corners last in the list win on a small shape, where all of them are close.
  return frame.handles.findLast(near) ?? null;
}

type Shape = Box & { rotation: number };

/** The shape after one of its handles went to `to`. The opposite side stays where it is. */
export function resized(
  node: PlainNode,
  handle: Corner | Side,
  to: Point,
  { keepRatio, lookup }: { keepRatio: boolean; lookup: Lookup },
): Shape {
  const way = WAYS[handle];
  const { x, y } = apply(invert(pageMatrix(node, lookup)), to);
  const across = way.x > 0 ? x : node.width - x;
  const down = way.y > 0 ? y : node.height - y;
  let width = way.x === 0 ? node.width : Math.max(across, 1);
  let height = way.y === 0 ? node.height : Math.max(down, 1);
  if (keepRatio && node.width > 0 && node.height > 0) {
    const scale =
      way.x === 0
        ? height / node.height
        : way.y === 0
          ? width / node.width
          : Math.max(width / node.width, height / node.height);
    width = node.width * scale;
    height = node.height * scale;
  }
  // A shape turns around its centre, so work out where that goes.
  const shift = rotate(
    { x: (way.x * (width - node.width)) / 2, y: (way.y * (height - node.height)) / 2 },
    node.rotation,
  );
  return {
    x: node.x + node.width / 2 + shift.x - width / 2,
    y: node.y + node.height / 2 + shift.y - height / 2,
    width,
    height,
    rotation: node.rotation,
  };
}

const STEP = 15;

/** How far the node is turned when its rotate handle is at `to`. */
export function turned(node: PlainNode, to: Point, inSteps: boolean, lookup: Lookup): number {
  const { x, y } = apply(invert(pageMatrix(node, lookup)), to);
  const angle = (Math.atan2(y - node.height / 2, x - node.width / 2) * 180) / Math.PI + 90;
  const rotation = node.rotation + angle;
  const rounded = inSteps ? Math.round(rotation / STEP) * STEP : Math.round(rotation);
  return ((rounded % 360) + 360) % 360;
}
