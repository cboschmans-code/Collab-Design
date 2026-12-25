import type { NodeType, SCHEMA_VERSION } from "./schema.js";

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
