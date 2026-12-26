import * as Y from "yjs";
import type {
  ConnectorEnd,
  ConnectorNode,
  FrameNode,
  ImageNode,
  NodeBase,
  NodeStyle,
  NodeType,
  ShapeNode,
  TextNode,
} from "./schema.js";

/** A node as ordinary values, for whoever draws it. Its text is a string instead of a `Y.Text`. */
export type PlainNode =
  ShapeNode | (Omit<TextNode, "text"> & { text: string }) | ImageNode | FrameNode | ConnectorNode;

export type PlainText = Extract<PlainNode, { type: "text" }>;

export interface PlainPage {
  id: string;
  name: string;
  background: string;
}

export const FONTS = ["Sans", "Serif", "Mono"] as const;
export const DEFAULT_BACKGROUND = "#f8fafc";

const NAMES: Record<NodeType, string> = {
  rect: "Rectangle",
  ellipse: "Ellipse",
  text: "Text",
  image: "Image",
  frame: "Frame",
  connector: "Connector",
};
const ANCHORS: readonly unknown[] = ["top", "right", "bottom", "left", "center"];
const COLOUR = /^#[0-9a-f]{6}$/i;
/** Further away, graphics cards can no longer tell one unit from the next. */
const FAR = 1_000_000;

export const isNodeType = (value: unknown): value is NodeType =>
  typeof value === "string" && Object.hasOwn(NAMES, value);

/**
 * Reads the fields of a node. They come from other people's browsers, so any of them can be anything:
 * what makes no sense gets a default. Null when there is nothing to draw.
 */
export function readNode(id: string, get: (field: string) => unknown): PlainNode | null {
  const type = get("type");
  const pageId = get("pageId");
  if (!isNodeType(type) || typeof pageId !== "string") return null;
  const x = get("x");
  const y = get("y");
  const width = get("width");
  const height = get("height");
  if (![x, y, width, height].every(Number.isFinite)) return null;
  const parentId = get("parentId");
  const base: Omit<NodeBase, "type"> = {
    id,
    pageId,
    // Connectors run from one frame to another, so they are in none.
    parentId: typeof parentId === "string" && type !== "connector" ? parentId : null,
    name: textOr(get("name"), NAMES[type]),
    x: between(x, -FAR, FAR, 0),
    y: between(y, -FAR, FAR, 0),
    width: between(width, 0, FAR, 0),
    height: between(height, 0, FAR, 0),
    rotation: between(get("rotation"), -FAR, FAR, 0) % 360,
    z: textOr(get("z"), ""),
    opacity: between(get("opacity"), 0, 1, 1),
    visible: get("visible") !== false,
    locked: get("locked") === true,
    style: readStyle(get("style")),
  };
  switch (type) {
    case "rect":
    case "ellipse":
      return { ...base, type };
    case "frame":
      return { ...base, type, clipContent: get("clipContent") !== false };
    case "image": {
      const fit = get("fit");
      return {
        ...base,
        type,
        assetId: textOr(get("assetId"), ""),
        fit: fit === "contain" || fit === "fill" ? fit : "cover",
      };
    }
    case "text": {
      const text = get("text");
      const align = get("align");
      const family = get("fontFamily");
      return {
        ...base,
        type,
        text: text instanceof Y.Text ? text.toJSON() : textOr(text, ""),
        fontFamily: FONTS.find((it) => it === family) ?? "Sans",
        fontSize: between(get("fontSize"), 1, 1000, 16),
        fontWeight: between(get("fontWeight"), 100, 900, 400),
        align: align === "center" || align === "right" ? align : "left",
        lineHeight: between(get("lineHeight"), 0.5, 5, 1.4),
      };
    }
    case "connector": {
      const from = readEnd(get("from"));
      const to = readEnd(get("to"));
      if (!from || !to) return null;
      const arrowStart = get("arrowStart") === true;
      return { ...base, type, from, to, arrowStart, arrowEnd: get("arrowEnd") !== false };
    }
  }
}

export function readPage(id: string, page: unknown): PlainPage | null {
  if (!(page instanceof Y.Map)) return null;
  const background: unknown = page.get("background");
  return {
    id,
    name: textOr(page.get("name"), "Page"),
    background: isColour(background) ? background : DEFAULT_BACKGROUND,
  };
}

/** For what is in the document as a `Y.Map` and on the clipboard as an object. */
export function getterOf(value: unknown): ((field: string) => unknown) | null {
  if (value instanceof Y.Map) return (field) => value.get(field) as unknown;
  if (typeof value !== "object" || value === null || Array.isArray(value)) return null;
  return (field) => (Object.hasOwn(value, field) ? Reflect.get(value, field) : undefined);
}

function readStyle(value: unknown): NodeStyle {
  const get = getterOf(value) ?? (() => undefined);
  const fill = get("fill");
  const stroke = get("stroke");
  return {
    ...(isColour(fill) && { fill }),
    ...(isColour(stroke) && { stroke }),
    strokeWidth: between(get("strokeWidth"), 0, 1000, 1),
    cornerRadius: between(get("cornerRadius"), 0, FAR, 0),
  };
}

function readEnd(value: unknown): ConnectorEnd | null {
  const get = getterOf(value);
  if (!get) return null;
  const nodeId = get("nodeId");
  const anchor = get("anchor");
  if (typeof nodeId === "string" && ANCHORS.includes(anchor)) {
    return { nodeId, anchor } as ConnectorEnd;
  }
  const x = get("x");
  const y = get("y");
  if (!Number.isFinite(x) || !Number.isFinite(y)) return null;
  return { x: between(x, -FAR, FAR, 0), y: between(y, -FAR, FAR, 0) };
}

export const isColour = (value: unknown): value is string =>
  typeof value === "string" && COLOUR.test(value);

const textOr = (value: unknown, fallback: string) => (typeof value === "string" ? value : fallback);

const between = (value: unknown, min: number, max: number, fallback: number) =>
  typeof value === "number" && Number.isFinite(value)
    ? Math.min(Math.max(value, min), max)
    : fallback;
