/** Stateless messages, as listed in the canvas sync doc. */
export type ServerMessage =
  | {
      type: "server.info";
      data: { yjsVersion: string; protocolVersion: number; snapshotVersion: number };
    }
  | { type: "saved"; data: { snapshotVersion: number; at: string } }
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

/** Raise it when old clients can no longer talk to this server. They then reload. */
export const PROTOCOL_VERSION = 1;

export function isFlush(payload: string): boolean {
  try {
    const message: unknown = JSON.parse(payload);
    return (
      typeof message === "object" &&
      message !== null &&
      "type" in message &&
      message.type === "flush"
    );
  } catch {
    return false;
  }
}
