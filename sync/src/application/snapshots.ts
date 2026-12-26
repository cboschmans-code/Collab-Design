import { buildProjection } from "@collab/canvas-model";
import * as Y from "yjs";
import { isAtOrBefore } from "../domain/snapshotPolicy.js";
import type { CanvasApi, LogEntry, Logger, UpdateLog } from "./ports.js";

const MAX_CONFLICTS = 3;

/** What this pod knows about a document that it has in memory. */
interface Progress {
  version: number;
  /** The log has, or had, updates that are in no snapshot that we know of. */
  unsaved: boolean;
  /** The last update that this pod logged. */
  lastLogged: string | null;
  editors: Set<string>;
  /** Logged by this pod since the last snapshot. */
  bytes: number;
}

export interface Saved {
  snapshotVersion: number;
  stateBytes: number;
}

/** Moves updates from the log to snapshots, and back into memory. */
export class Snapshots {
  private readonly documents = new WeakMap<Y.Doc, Progress>();

  constructor(
    private readonly canvas: CanvasApi,
    private readonly log: UpdateLog,
    private readonly yjsVersion: string,
    private readonly logger: Logger,
    /** Marks changes that this pod need not store: another pod has them, or a snapshot. */
    private readonly origin: unknown,
  ) {}

  /**
   * Fills a document, or adds what it missed. Reads the log first: an update leaves it only after it
   * is in a snapshot, so what is not in the log is in the state that is read next. The other way
   * round, an update can be in neither.
   */
  async load(documentId: string, document: Y.Doc): Promise<void> {
    const entries = await this.log.read(documentId);
    const { state, snapshotVersion } = await this.canvas.loadState(documentId);
    const progress = this.of(document);
    progress.version = snapshotVersion;
    // A pod that crashed may have left them.
    if (entries.length > 0) progress.unsaved = true;
    if (state.length > 0) Y.applyUpdate(document, state, this.origin);
    this.replay(documentId, document, entries);
  }

  versionOf(document: Y.Doc): number {
    return this.of(document).version;
  }

  isUnsaved(document: Y.Doc): boolean {
    return this.of(document).unsaved;
  }

  bytesSinceSnapshot(document: Y.Doc): number {
    return this.of(document).bytes;
  }

  logged(document: Y.Doc, entry: { id: string; editorId: string; bytes: number }): void {
    const progress = this.of(document);
    progress.unsaved = true;
    progress.bytes += entry.bytes;
    progress.editors.add(entry.editorId);
    if (!progress.lastLogged || isAtOrBefore(progress.lastLogged, entry.id)) {
      progress.lastLogged = entry.id;
    }
  }

  /** Someone else logged something that is still not in a snapshot. */
  foundUnsaved(document: Y.Doc): void {
    this.of(document).unsaved = true;
  }

  /** The document is deleted: nothing in memory is worth keeping. */
  forget(document: Y.Doc): void {
    Object.assign(this.of(document), { unsaved: false, lastLogged: null, bytes: 0 });
  }

  /** Stores what the log has. Null when there was nothing to store. */
  async store(documentId: string, document: Y.Doc): Promise<Saved | null> {
    const progress = this.of(document);
    const entries = await this.log.read(documentId);
    this.replay(documentId, document, entries);
    const bytesBefore = progress.bytes;
    // With an empty log, another pod has stored our updates, or Redis has lost them.
    const streamId = entries.at(-1)?.id ?? progress.lastLogged;
    if (streamId === null) {
      progress.unsaved = false;
      return null;
    }
    const editors = new Set([...progress.editors, ...entries.map((it) => it.editorId)]);

    for (let conflicts = 0; ; conflicts++) {
      const state = this.encode(document);
      const answer = await this.canvas.storeSnapshot(documentId, {
        state,
        projection: this.projectionOf(documentId, document),
        baseVersion: progress.version,
        editorIds: [...editors],
        yjsVersion: this.yjsVersion,
        streamId,
      });
      if (answer === "conflict") {
        if (conflicts === MAX_CONFLICTS) throw new Error("Other pods keep storing this document");
        const stored = await this.canvas.loadState(documentId);
        Y.applyUpdate(document, stored.state, this.origin);
        progress.version = stored.snapshotVersion;
        if (entries.length > 0 || !hasEverything(stored.state, document)) continue;
        this.settle(progress, streamId, bytesBefore);
        return null;
      }
      progress.version = answer;
      this.settle(progress, streamId, bytesBefore);
      await this.log.trimThrough(documentId, streamId).catch((error: unknown) => {
        // The next snapshot trims it. Until then, reading the log only takes longer.
        this.logger.warn({ documentId, error: String(error) }, "could not trim the log");
      });
      return { snapshotVersion: answer, stateBytes: state.length };
    }
  }

  private of(document: Y.Doc): Progress {
    let progress = this.documents.get(document);
    if (!progress) {
      progress = { version: 0, unsaved: false, lastLogged: null, editors: new Set(), bytes: 0 };
      this.documents.set(document, progress);
    }
    return progress;
  }

  /** People may have gone on while the snapshot was on its way. */
  private settle(progress: Progress, streamId: string, bytes: number) {
    progress.bytes -= bytes;
    if (progress.lastLogged && !isAtOrBefore(progress.lastLogged, streamId)) return;
    progress.lastLogged = null;
    progress.unsaved = false;
    progress.editors.clear();
  }

  private replay(documentId: string, document: Y.Doc, entries: LogEntry[]) {
    document.transact(() => {
      for (const { id, update } of entries) {
        try {
          Y.applyUpdate(document, update, this.origin);
        } catch (error) {
          // One bad entry may not keep everyone out of the document.
          this.logger.error({ documentId, id, error: String(error) }, "skipped a broken update");
        }
      }
    }, this.origin);
  }

  /**
   * Compares state vectors. Loading the state into a new document would find more kinds of damage,
   * but costs about a third of the CPU of a snapshot.
   */
  private encode(document: Y.Doc): Uint8Array {
    const state = Y.encodeStateAsUpdate(document);
    const encoded = Y.decodeStateVector(Y.encodeStateVectorFromUpdate(state));
    const expected = Y.decodeStateVector(Y.encodeStateVector(document));
    const same =
      encoded.size === expected.size &&
      [...expected].every(([client, clock]) => encoded.get(client) === clock);
    if (!same) throw new Error("The encoded state does not match the document");
    return state;
  }

  private projectionOf(documentId: string, document: Y.Doc): string | null {
    try {
      const { projection, skipped } = buildProjection(document, documentId);
      if (skipped > 0)
        this.logger.warn({ documentId, skipped }, "left nodes out of the projection");
      return JSON.stringify(projection);
    } catch (error) {
      this.logger.error({ documentId, error: String(error) }, "could not build the projection");
      return null;
    }
  }
}

function hasEverything(state: Uint8Array, document: Y.Doc): boolean {
  const stored = new Y.Doc();
  Y.applyUpdate(stored, state);
  const same = Y.equalSnapshots(Y.snapshot(stored), Y.snapshot(document));
  stored.destroy();
  return same;
}
