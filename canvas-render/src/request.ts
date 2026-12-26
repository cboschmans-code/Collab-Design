import type { RenderJob } from "@collab/web/render";
import { z } from "zod";
import { Refusal } from "./refusal.js";

export interface RenderRequest extends RenderJob {
  snapshot: Buffer;
  assetUrls: ReadonlyMap<string, string>;
}

const side = z.number().int().min(16).max(4_096);

const schema = z.object({
  snapshot: z.base64().min(1),
  format: z.enum(["png", "pdf"]),
  pageId: z.string().min(1).nullish(),
  scale: z.number().min(0.5).max(4).default(1),
  frame: z.object({ width: side, height: side }).nullish(),
  assetUrls: z.record(z.string(), z.url()).default({}),
});

/** @param storage where pictures may come from: this service must not fetch anything else */
export function readRequest(body: Buffer, storage: string): RenderRequest {
  let json: unknown;
  try {
    json = JSON.parse(body.toString("utf8"));
  } catch {
    throw new Refusal("INVALID_REQUEST", "not JSON");
  }
  const result = schema.safeParse(json);
  if (!result.success) {
    const fields = new Set(result.error.issues.map((it) => String(it.path[0] ?? "body")));
    throw new Refusal("INVALID_REQUEST", [...fields].join(", "));
  }
  const { snapshot, assetUrls, pageId, frame, format, scale } = result.data;
  const { origin } = new URL(storage);
  if (Object.values(assetUrls).some((it) => new URL(it).origin !== origin)) {
    throw new Refusal("INVALID_REQUEST", "assetUrls");
  }
  return {
    snapshot: Buffer.from(snapshot, "base64"),
    assetUrls: new Map(Object.entries(assetUrls)),
    format,
    scale,
    pageId: pageId ?? undefined,
    frame: frame ?? undefined,
  };
}
