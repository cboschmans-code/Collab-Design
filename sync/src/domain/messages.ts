/** Stateless messages, as listed in the canvas sync doc. */
export type ServerMessage =
  | {
      type: "server.info";
      data: { yjsVersion: string; protocolVersion: number; snapshotVersion: number };
    }
  /** With a `flushId`, it is the answer to that `flush`. */
  | { type: "saved"; data: { snapshotVersion: number; at: string; flushId?: string } }
  | { type: "access.changed"; data: { access: "EDIT" | "VIEW" } }
  | { type: "limit.editors"; data: { max: number } }
  | { type: "size.warning"; data: { bytes: number; softLimit: number } }
  | { type: "readonly.redis"; data: Record<string, never> }
  /** `comment.changed` and the like: passed on as Canvas sent them. */
  | { type: DocumentEventType; data: Record<string, unknown> };

export const DOCUMENT_EVENTS = [
  "comment.changed",
  "document.renamed",
  "thumbnail.updated",
] as const;
export type DocumentEventType = (typeof DOCUMENT_EVENTS)[number];

const MAX_FLUSH_ID = 64;

/** What a client asks for with `flush`. Null for anything else. */
export function flushOf(payload: string): { flushId?: string } | null {
  try {
    const message = JSON.parse(payload) as { type?: unknown; data?: { flushId?: unknown } } | null;
    if (message?.type !== "flush") return null;
    const flushId = message.data?.flushId;
    return typeof flushId === "string" && flushId.length <= MAX_FLUSH_ID ? { flushId } : {};
  } catch {
    return null;
  }
}
