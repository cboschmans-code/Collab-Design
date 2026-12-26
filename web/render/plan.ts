import type { Box } from "@collab/canvas-model";
import type { RenderJob } from "./job";

export interface Plan {
  /** In pixels. */
  width: number;
  height: number;
  /** Pixels per unit of the canvas. */
  zoom: number;
  /** What is in the top left corner. */
  x: number;
  y: number;
}

/** Around everything on the page, in units of the canvas. */
const MARGIN = 20;
/** In a frame, as a part of its size. */
const FRAME_MARGIN = 0.05;
/** A few small shapes should not fill a thumbnail. */
const MAX_FRAME_ZOOM = 4;
/** What a page without anything on it looks like. */
const EMPTY: Box = { x: 0, y: 0, width: 800, height: 600 };

/** More does not fit in the memory of the pod, or in one canvas of the browser. */
export const MAX_SIDE = 16_384;
export const MAX_PIXELS = 50_000_000;

/** How large the picture gets, and which part of the canvas is where in it. */
export function planOf(drawn: Box | null, { scale, frame }: Pick<RenderJob, "scale" | "frame">) {
  const { x, y, width, height } = drawn ?? EMPTY;
  if (frame) {
    const room = 1 - 2 * FRAME_MARGIN;
    const zoom = Math.min(
      (frame.width * room) / Math.max(width, 1),
      (frame.height * room) / Math.max(height, 1),
      MAX_FRAME_ZOOM,
    );
    return {
      ...frame,
      zoom,
      x: x + (width - frame.width / zoom) / 2,
      y: y + (height - frame.height / zoom) / 2,
    } satisfies Plan;
  }
  const [across, down] = [width + 2 * MARGIN, height + 2 * MARGIN];
  const zoom = Math.min(
    scale,
    MAX_SIDE / across,
    MAX_SIDE / down,
    Math.sqrt(MAX_PIXELS / across / down),
  );
  return {
    width: Math.max(Math.floor(across * zoom), 1),
    height: Math.max(Math.floor(down * zoom), 1),
    zoom,
    x: x - MARGIN,
    y: y - MARGIN,
  } satisfies Plan;
}

/** PDF readers support pages of up to 200 inches. */
const MAX_PAPER = 200 * 96;

/** A unit of the canvas is a CSS pixel on paper, whatever the scale: that only makes it sharper. */
export function paperOf({ width, height, zoom }: Plan) {
  const shrink = Math.min(1, MAX_PAPER / (width / zoom), MAX_PAPER / (height / zoom));
  return { width: (width / zoom) * shrink, height: (height / zoom) * shrink };
}
