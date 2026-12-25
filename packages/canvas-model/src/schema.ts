import type * as Y from "yjs";

/** Version of the Yjs document schema and of the projection built from it. */
export const SCHEMA_VERSION = 1;

export type NodeType = "rect" | "ellipse" | "text" | "image" | "frame" | "connector";

export interface NodeStyle {
  fill?: string;
  stroke?: string;
  strokeWidth?: number;
  cornerRadius?: number;
}

/** Positions and sizes are in canvas units, rotation in degrees. */
export interface NodeBase {
  id: string;
  pageId: string;
  /** The frame that holds this node, or null at the top level. */
  parentId: string | null;
  type: NodeType;
  name: string;
  x: number;
  y: number;
  width: number;
  height: number;
  rotation: number;
  /** Fractional index that sets the stacking order. */
  z: string;
  opacity: number;
  visible: boolean;
  locked: boolean;
  style: NodeStyle;
}

export interface ShapeNode extends NodeBase {
  type: "rect" | "ellipse";
}

export interface TextNode extends NodeBase {
  type: "text";
  text: Y.Text;
  fontFamily: string;
  fontSize: number;
  fontWeight: number;
  align: "left" | "center" | "right";
  lineHeight: number;
}

export interface ImageNode extends NodeBase {
  type: "image";
  assetId: string;
  fit: "fill" | "contain" | "cover";
}

export interface FrameNode extends NodeBase {
  type: "frame";
  clipContent: boolean;
}

export type ConnectorEnd =
  | { nodeId: string; anchor: "top" | "right" | "bottom" | "left" | "center" }
  | { x: number; y: number };

export interface ConnectorNode extends NodeBase {
  type: "connector";
  from: ConnectorEnd;
  to: ConnectorEnd;
  arrowStart: boolean;
  arrowEnd: boolean;
}

export type CanvasNode = ShapeNode | TextNode | ImageNode | FrameNode | ConnectorNode;
