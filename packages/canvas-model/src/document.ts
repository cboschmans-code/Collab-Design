import * as Y from "yjs";
import { SCHEMA_VERSION } from "./schema.js";

/** Origin of every transaction a user makes. Undo tracks only this one. */
export const LOCAL_ORIGIN = "local";

/** The top-level types of a canvas document. Nothing else should read them by name. */
export function canvasRoots(doc: Y.Doc) {
  return {
    meta: doc.getMap<unknown>("meta"),
    pageOrder: doc.getArray<string>("pageOrder"),
    pages: doc.getMap<Y.Map<unknown>>("pages"),
    nodes: doc.getMap<Y.Map<unknown>>("nodes"),
  };
}

/** Marks an empty document with the schema version. Does nothing when it is already marked. */
export function initDocument(doc: Y.Doc): void {
  const { meta } = canvasRoots(doc);
  if (meta.has("schemaVersion")) return;
  doc.transact(() => meta.set("schemaVersion", SCHEMA_VERSION), LOCAL_ORIGIN);
}
