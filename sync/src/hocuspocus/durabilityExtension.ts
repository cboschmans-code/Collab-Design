import type { beforeSyncPayload, Extension } from "@hocuspocus/server";
import { messageYjsSyncStep2, messageYjsUpdate } from "y-protocols/sync";
import * as Y from "yjs";
import type { Logger, UpdateLog } from "../application/ports.js";
import type { Snapshots } from "../application/snapshots.js";
import { CloseCode } from "../domain/closeCodes.js";
import { Refusal } from "../domain/refusal.js";
import { readOnlyDrops, updateBytes, updates } from "../metrics.js";
import type { PersistenceExtension } from "./persistenceExtension.js";
import { type Context, FROM_ELSEWHERE, sessionOf, tell } from "./rooms.js";

/** An update without changes has two zeros: no structs, and no deletions. */
const EMPTY_BYTES = 2;

export interface ForceAfter {
  entries: number;
  bytes: number;
}

/** Puts every update in the log before Hocuspocus applies it, confirms it and passes it on. */
export class DurabilityExtension implements Extension<Context> {
  readonly extensionName = "durability";

  constructor(
    private readonly log: UpdateLog,
    private readonly snapshots: Snapshots,
    private readonly persistence: PersistenceExtension,
    private readonly forceAfter: ForceAfter,
    private readonly logger: Logger,
  ) {}

  async beforeSync(it: beforeSyncPayload<Context>): Promise<void> {
    const { type, payload, connection, document, documentName } = it;
    if (type !== messageYjsSyncStep2 && type !== messageYjsUpdate) return;
    // Hocuspocus drops these itself, but only after this hook.
    if (connection.readOnly) {
      if (type === messageYjsUpdate) readOnlyDrops.add(1);
      return;
    }
    if (payload.length <= EMPTY_BYTES) return;
    // The first message has all deletions, also when there is nothing new. Logging those would make
    // a new version each time someone opens the canvas.
    if (type === messageYjsSyncStep2 && Y.snapshotContainsUpdate(Y.snapshot(document), payload)) {
      return;
    }
    // What cannot be read may not get in the log, where everyone who opens the canvas reads it.
    Y.decodeUpdate(payload);

    const { userId, id: connectionId } = sessionOf(connection);
    let entry;
    try {
      entry = await this.log.append(documentName, userId, payload);
    } catch (error) {
      this.logger.warn(
        { documentId: documentName, userId, connectionId, error: String(error) },
        "refused an update",
      );
      tell(connection, { type: "readonly.redis", data: {} });
      // With only an error, Hocuspocus leaves the socket open, and the client never tries again.
      connection.webSocket.close(CloseCode.TryAgainLater, String(CloseCode.TryAgainLater));
      throw new Refusal(CloseCode.TryAgainLater);
    }
    const bytes = payload.length;
    updates.add(1);
    updateBytes.record(bytes);
    this.snapshots.logged(document, { id: entry.id, editorId: userId, bytes });
    // The access changed while we waited: Hocuspocus drops the update, but the other pods have it.
    if (connection.readOnly) Y.applyUpdate(document, payload, FROM_ELSEWHERE);
    if (
      entry.entries > this.forceAfter.entries ||
      this.snapshots.bytesSinceSnapshot(document) > this.forceAfter.bytes
    ) {
      this.persistence.saveSoon(document);
    }
  }
}
