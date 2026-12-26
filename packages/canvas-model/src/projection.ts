import * as Y from "yjs";
import { connectorPath } from "./connectors.js";
import { canvasRoots } from "./document.js";
import { readNodes } from "./edits.js";
import { boxAround } from "./geometry.js";
import { isNodeType } from "./read.js";
import { type NodeType, SCHEMA_VERSION } from "./schema.js";
import { buildTree, type Layer } from "./tree.js";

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

interface Candidate extends Layer {
  layer: ProjectedLayer;
  pageId: string;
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
    const candidate = toCandidate(id, node);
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
  const lines = connectorBounds(doc);
  const projected: ProjectedPage[] = [];
  for (const id of ids) {
    const page = pages.get(id);
    if (!(page instanceof Y.Map)) {
      skipped++;
      continue;
    }
    const tree = buildTree(byPage.get(id) ?? []);
    const layers = tree.all.map(({ layer }) => ({
      ...layer,
      parentId: tree.parents.get(layer.id) ?? null,
      bounds: lines.get(layer.id) ?? layer.bounds,
    }));
    projected.push({ id, name: stringOr(page.get("name"), ""), layers });
  }
  return {
    projection: { documentId, schemaVersion: SCHEMA_VERSION, pages: projected },
    skipped,
  };
}

/** Where the lines are now. They follow their nodes, so the document does not say. */
function connectorBounds(doc: Y.Doc): Map<string, ProjectedLayer["bounds"]> {
  const nodes = readNodes(doc);
  const bounds = new Map<string, ProjectedLayer["bounds"]>();
  for (const node of nodes.values()) {
    const path = node.type === "connector" && connectorPath(node, (id) => nodes.get(id));
    if (!path) continue;
    const { x, y, width, height } = boxAround(path);
    bounds.set(node.id, [x, y, width, height]);
  }
  return bounds;
}

function toCandidate(id: string, node: unknown): Candidate | null {
  if (!(node instanceof Y.Map)) return null;
  const type: unknown = node.get("type");
  const pageId: unknown = node.get("pageId");
  const bounds = ["x", "y", "width", "height"].map((key): unknown => node.get(key));
  if (!isNodeType(type) || typeof pageId !== "string" || !bounds.every(Number.isFinite)) {
    return null;
  }
  const parent: unknown = node.get("parentId");
  const parentId = typeof parent === "string" && type !== "connector" ? parent : null;
  const layer: ProjectedLayer = {
    id,
    type,
    name: stringOr(node.get("name"), ""),
    parentId,
    bounds: bounds as ProjectedLayer["bounds"],
  };
  if (type === "text") {
    const text: unknown = node.get("text");
    const content = text instanceof Y.Text ? text.toJSON() : "";
    layer.text = content ? [content] : [];
  }
  const assetId: unknown = node.get("assetId");
  if (type === "image" && typeof assetId === "string") layer.assetId = assetId;
  return { id, layer, pageId, parentId, z: stringOr(node.get("z"), "") };
}

const stringOr = (value: unknown, fallback: string) =>
  typeof value === "string" ? value : fallback;
