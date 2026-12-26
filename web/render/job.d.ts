/** What canvas-render and the page in this folder say to each other. */

export interface RenderJob {
  format: "png" | "pdf";
  /** The first page when there is none. */
  pageId?: string | undefined;
  /** Pixels per unit of the canvas. */
  scale: number;
  /** A picture of exactly this size, with the whole page in it. Then `scale` does not count. */
  frame?: { width: number; height: number } | undefined;
}

export type RenderFailure = "UNREADABLE_SNAPSHOT" | "PAGE_NOT_FOUND" | "PICTURE_UNAVAILABLE";

export type RenderResult =
  /** The PNG as base64. */
  | { png: string }
  /** The page now shows the picture, and has to be printed on paper of this size, in CSS pixels. */
  | { paper: { width: number; height: number } }
  | { failure: RenderFailure };

declare global {
  /** Reads the document from `/snapshot` and pictures from `/pictures/{assetId}`. */
  function renderCanvas(job: RenderJob): Promise<RenderResult>;
}
