import type { Box, Point } from "@collab/canvas-model";
import type { Guide } from "../editorState";

const NEAR_PX = 6;

type Axis = "x" | "y";
const sizeOf = (box: Box, axis: Axis) => (axis === "x" ? box.width : box.height);
/** Both sides and the middle. */
const linesOf = (box: Box, axis: Axis) =>
  [0, 0.5, 1].map((part) => box[axis] + part * sizeOf(box, axis));

/** Pulls a box that moves in line with others that are near, and says along which lines. */
export function snap(
  box: Box,
  others: readonly Box[],
  zoom: number,
): { by: Point; guides: Guide[] } {
  const by = { x: 0, y: 0 };
  for (const axis of ["x", "y"] as const) {
    let nearest = NEAR_PX / zoom;
    const own = linesOf(box, axis);
    for (const other of others) {
      for (const line of linesOf(other, axis)) {
        for (const mine of own) {
          if (Math.abs(line - mine) >= nearest) continue;
          nearest = Math.abs(line - mine);
          by[axis] = line - mine;
        }
      }
    }
  }
  const placed = { ...box, x: box.x + by.x, y: box.y + by.y };
  return { by, guides: [...guidesAlong("x", placed, others), ...guidesAlong("y", placed, others)] };
}

function guidesAlong(axis: Axis, box: Box, others: readonly Box[]): Guide[] {
  const across = axis === "x" ? "y" : "x";
  return linesOf(box, axis).flatMap((at) => {
    const inLine = others.filter((it) =>
      linesOf(it, axis).some((line) => Math.abs(line - at) < 0.01),
    );
    if (inLine.length === 0) return [];
    const all = [box, ...inLine];
    return [
      {
        axis,
        at,
        from: Math.min(...all.map((it) => it[across])),
        to: Math.max(...all.map((it) => it[across] + sizeOf(it, across))),
      },
    ];
  });
}
