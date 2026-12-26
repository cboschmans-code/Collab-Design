import * as Y from "yjs";
import { canvasRoots } from "./document.js";
import { type NodeType, SCHEMA_VERSION } from "./schema.js";

/** The JSON form of a canvas, as described by contracts/canvas-projection/v1.json. */
export interface CanvasProjection {
  documentId: string;
  schemaVersion: typeof SCHEMA_VERSION;
  pages: ProjectedPage[];
}

export interface ProjectedPage {
  id: string;
  name: string;
  /** In stacking order. */
  layers: ProjectedLayer[];
}

export interface ProjectedLayer {
  id: string;
  type: NodeType;
  name: string;
  parentId: string | null;
  bounds: [x: number, y: number, width: number, height: number];
  text?: string[];
  assetId?: string;
}

const NODE_TYPES: ReadonlySet<unknown> = new Set<NodeType>([
  "rect",
  "ellipse",
  "text",
  "image",
  "frame",
  "connector",
]);

interface Candidate {
  layer: ProjectedLayer;
  pageId: string;
  z: string;
}

/**
 * Builds the projection. A document comes from browsers, so any field can be anything: what makes no
 * sense is left out and counted, and never fails.
 */
export function buildProjection(
  doc: Y.Doc,
  documentId: string,
): { projection: CanvasProjection; skipped: number } {
  const { pageOrder, pages, nodes } = canvasRoots(doc);
  let skipped = 0;
  const byPage = new Map<string, Candidate[]>();
  for (const [id, node] of nodes) {
    const candidate = readNode(id, node);
    if (!candidate || !pages.has(candidate.pageId)) {
      skipped++;
      continue;
    }
    const siblings = byPage.get(candidate.pageId) ?? [];
    siblings.push(candidate);
    byPage.set(candidate.pageId, siblings);
  }

  // Two people can add the same page to the order, or remove a page that another one still edits.
  const ids = new Set([...pageOrder, ...[...pages.keys()].sort()].filter((id) => pages.has(id)));
  const projected: ProjectedPage[] = [];
  for (const id of ids) {
    const page = pages.get(id);
    if (!(page instanceof Y.Map)) {
      skipped++;
      continue;
    }
    const layers = inStackingOrder(byPage.get(id) ?? []);
    projected.push({ id, name: stringOr(page.get("name"), ""), layers });
  }
  return {
    projection: { documentId, schemaVersion: SCHEMA_VERSION, pages: projected },
    skipped,
  };
}

function readNode(id: string, node: unknown): Candidate | null {
  if (!(node instanceof Y.Map)) return null;
  const type: unknown = node.get("type");
  const pageId: unknown = node.get("pageId");
  const bounds = ["x", "y", "width", "height"].map((key): unknown => node.get(key));
  if (!NODE_TYPES.has(type) || typeof pageId !== "string" || !bounds.every(Number.isFinite)) {
    return null;
  }
  const parentId: unknown = node.get("parentId");
  const layer: ProjectedLayer = {
    id,
    type: type as NodeType,
    name: stringOr(node.get("name"), ""),
    parentId: typeof parentId === "string" ? parentId : null,
    bounds: bounds as ProjectedLayer["bounds"],
  };
  if (type === "text") {
    const text: unknown = node.get("text");
    const content = text instanceof Y.Text ? text.toJSON() : "";
    layer.text = content ? [content] : [];
  }
  const assetId: unknown = node.get("assetId");
  if (type === "image" && typeof assetId === "string") layer.assetId = assetId;
  return { layer, pageId, z: stringOr(node.get("z"), "") };
}

/** From back to front: a frame, then what is in it, then what is in front of the frame. */
function inStackingOrder(candidates: Candidate[]): ProjectedLayer[] {
  candidates.sort((a, b) => compare(a.z, b.z) || compare(a.layer.id, b.layer.id));
  const known = new Set(candidates.map((it) => it.layer.id));
  const children = new Map<string | null, ProjectedLayer[]>();
  for (const { layer } of candidates) {
    // Its frame may be gone, or on another page.
    if (layer.parentId !== null && !known.has(layer.parentId)) layer.parentId = null;
    const siblings = children.get(layer.parentId) ?? [];
    siblings.push(layer);
    children.set(layer.parentId, siblings);
  }

  const ordered = new Set<ProjectedLayer>();
  const add = (first: ProjectedLayer) => {
    // Not recursive: nesting has no limit.
    const stack = [first];
    for (let layer = stack.pop(); layer; layer = stack.pop()) {
      if (ordered.has(layer)) continue;
      ordered.add(layer);
      stack.push(...(children.get(layer.id) ?? []).toReversed());
    }
  };
  children.get(null)?.forEach(add);
  // Two people who move two frames into each other at the same moment leave a loop without a top.
  for (const { layer } of candidates) {
    if (ordered.has(layer)) continue;
    layer.parentId = null;
    add(layer);
  }
  return [...ordered];
}

/** Not localeCompare: fractional indexes sort by character code. */
const compare = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

const stringOr = (value: unknown, fallback: string) =>
  typeof value === "string" ? value : fallback;
