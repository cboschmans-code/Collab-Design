import type { PlainNode, Point } from "@collab/canvas-model";
import { Container, Graphics, Matrix, Text, type Texture } from "pixi.js";
import { DEFAULT_INK, familyOf, type TextFonts, type TextNode, weightOf } from "./fonts";
import { makeTextPrecise } from "./preciseText";

const MISSING = "#e2e8f0";
const ARROW = 10;

/** What a node itself looks like, from its top left corner. What is in a frame is drawn apart. */
export type Body = Graphics | Text;

export const createBody = (node: PlainNode): Body =>
  node.type === "text" ? new Text({ anchor: 0 }) : new Graphics();

export function drawBody(
  body: Body,
  node: PlainNode,
  {
    path,
    texture,
    fonts,
  }: { path: readonly Point[] | null; texture: Texture | null; fonts: TextFonts },
) {
  if (body instanceof Text) {
    // Until its font is there, it stays as it was.
    if (node.type === "text" && fonts.isReady(node)) drawText(body, node);
    return;
  }
  body.clear();
  switch (node.type) {
    case "rect":
    case "frame":
      box(body, node);
      paint(body, node);
      break;
    case "ellipse":
      body.ellipse(node.width / 2, node.height / 2, node.width / 2, node.height / 2);
      paint(body, node);
      break;
    case "image":
      drawImage(body, node, texture);
      break;
    case "connector":
      if (path) drawConnector(body, node, path);
  }
}

function box(graphics: Graphics, { width, height, style }: PlainNode) {
  const radius = Math.min(style.cornerRadius ?? 0, width / 2, height / 2);
  if (radius > 0) graphics.roundRect(0, 0, width, height, radius);
  else graphics.rect(0, 0, width, height);
}

/** The shape of a frame, to cut off what sticks out. */
export function drawMask(mask: Graphics, node: PlainNode) {
  mask.clear();
  box(mask, node);
  mask.fill("#ffffff");
}

function paint(graphics: Graphics, { style: { fill, stroke, strokeWidth = 1 } }: PlainNode) {
  if (fill) graphics.fill(fill);
  if (stroke && strokeWidth > 0) graphics.stroke({ color: stroke, width: strokeWidth });
}

function drawImage(
  graphics: Graphics,
  node: Extract<PlainNode, { type: "image" }>,
  texture: Texture | null,
) {
  const { width, height, fit } = node;
  if (!texture) {
    box(graphics, node);
    graphics.fill(MISSING);
    return;
  }
  let [across, down] = [width / texture.width, height / texture.height];
  if (fit !== "fill") {
    across = down = fit === "cover" ? Math.max(across, down) : Math.min(across, down);
  }
  const [shownWidth, shownHeight] = [texture.width * across, texture.height * down];
  const [left, top] = [(width - shownWidth) / 2, (height - shownHeight) / 2];
  if (fit === "contain") graphics.rect(left, top, shownWidth, shownHeight);
  else box(graphics, node);
  graphics.fill({
    texture,
    textureSpace: "global",
    matrix: new Matrix(across, 0, 0, down, left, top),
  });
  const { stroke, strokeWidth = 1 } = node.style;
  if (stroke && strokeWidth > 0) {
    box(graphics, node);
    graphics.stroke({ color: stroke, width: strokeWidth });
  }
}

function drawConnector(
  graphics: Graphics,
  { style, arrowStart, arrowEnd }: Extract<PlainNode, { type: "connector" }>,
  path: readonly Point[],
) {
  const [start, ...rest] = path;
  if (!start) return;
  const { stroke = DEFAULT_INK, strokeWidth = 1 } = style;
  graphics.moveTo(start.x, start.y);
  for (const it of rest) graphics.lineTo(it.x, it.y);
  graphics.stroke({ color: stroke, width: strokeWidth, join: "round" });
  const size = ARROW + strokeWidth * 2;
  if (arrowEnd) arrow(graphics, path.at(-2), path.at(-1), size, stroke);
  if (arrowStart) arrow(graphics, path[1], path[0], size, stroke);
}

function arrow(
  graphics: Graphics,
  from: Point | undefined,
  to: Point | undefined,
  size: number,
  colour: string,
) {
  if (!from || !to) return;
  const length = Math.hypot(to.x - from.x, to.y - from.y) || 1;
  const [x, y] = [((to.x - from.x) / length) * size, ((to.y - from.y) / length) * size];
  graphics
    .poly([to.x, to.y, to.x - x - y / 2, to.y - y + x / 2, to.x - x + y / 2, to.y - y - x / 2])
    .fill(colour);
}

const SIDES = { left: 0, center: 0.5, right: 1 };

function drawText(text: Text, node: TextNode) {
  makeTextPrecise();
  const side = SIDES[node.align];
  text.text = node.text;
  text.anchor.set(side, 0);
  text.position.set(node.width * side, 0);
  text.style = {
    fontFamily: familyOf(node),
    fontSize: node.fontSize,
    fontWeight: weightOf(node) as "400",
    fill: node.style.fill ?? DEFAULT_INK,
    align: node.align,
    lineHeight: node.fontSize * node.lineHeight,
    wordWrap: true,
    wordWrapWidth: Math.max(node.width, 1),
    breakWords: true,
    whiteSpace: "pre",
  };
}

/** Puts a container where the node is, turned around its centre. */
export function place(container: Container, node: PlainNode) {
  container.alpha = node.opacity;
  container.visible = node.visible;
  if (node.type === "connector") return; // its line is on the page already
  container.pivot.set(node.width / 2, node.height / 2);
  container.position.set(node.x + node.width / 2, node.y + node.height / 2);
  container.angle = node.rotation;
}
