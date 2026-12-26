import type {
  afterLoadDocumentPayload,
  beforeUnloadDocumentPayload,
  Document,
  Extension,
  Hocuspocus,
  onLoadDocumentPayload,
  onStatelessPayload,
  onStoreDocumentPayload,
} from "@hocuspocus/server";
import { DocumentGone, type Logger, type UpdateLog } from "../application/ports.js";
import type { Snapshots } from "../application/snapshots.js";
import { CloseCode } from "../domain/closeCodes.js";
import { flushOf } from "../domain/messages.js";
import { Refusal } from "../domain/refusal.js";
import { ageOf, isLarge, retryDelay, SOFT_LIMIT_BYTES } from "../domain/snapshotPolicy.js";
import { snapshotFailures } from "../metrics.js";
import { type Context, end, FROM_ELSEWHERE, type Rooms, sessionOf, tell } from "./rooms.js";

export interface StoreIntervals {
  /** How often the logs of open documents are checked, and how old an entry in them may get. */
  sweepMs: number;
  unsavedMs: number;
  /** The same for documents that nobody has open. */
  rescueMs: number;
}

/** Many documents may want a snapshot at once, such as on shutdown. Each takes CPU and memory. */
const AT_ONCE = 8;

/** Loads documents, and has their snapshots made. */
export class PersistenceExtension implements Extension<Context> {
  readonly extensionName = "persistence";
  private readonly failures = new Map<string, { count: number; again: NodeJS.Timeout }>();
  private readonly saving = new Set<string>();
  private readonly flushing = new Set<string>();
  private readonly timers: NodeJS.Timeout[];
  private readonly slots = new Slots(AT_ONCE);
  private stopping = false;

  constructor(
    private readonly hocuspocus: Hocuspocus<Context>,
    private readonly rooms: Rooms,
    private readonly snapshots: Snapshots,
    private readonly log: UpdateLog,
    private readonly logger: Logger,
    { sweepMs, unsavedMs, rescueMs }: StoreIntervals,
    private readonly loadFailed: (documentId: string, refusal: Refusal) => void,
  ) {
    this.timers = [
      setInterval(() => void this.sweep(unsavedMs), sweepMs),
      // Not all pods at the same moment.
      setInterval(() => void this.rescue(rescueMs), rescueMs * (0.9 + Math.random() * 0.2)),
    ];
  }

  async onLoadDocument({ documentName, document }: onLoadDocumentPayload<Context>): Promise<void> {
    try {
      await this.snapshots.load(documentName, document);
    } catch (error) {
      const gone = error instanceof DocumentGone;
      this.logger.warn({ documentId: documentName, error: String(error) }, "could not load");
      const refusal = new Refusal(gone ? CloseCode.DocumentDeleted : CloseCode.TryAgainLater);
      this.loadFailed(documentName, refusal);
      throw refusal;
    }
  }

  afterLoadDocument({ document }: afterLoadDocumentPayload<Context>): Promise<void> {
    if (this.snapshots.isUnsaved(document)) this.schedule(document);
    return Promise.resolve();
  }

  async onStoreDocument({ document }: onStoreDocumentPayload<Context>): Promise<void> {
    await this.slots.run(() => this.store(document));
  }

  /** Keeps the document until everything in it is stored. */
  beforeUnloadDocument({ document }: beforeUnloadDocumentPayload): Promise<void> {
    if (this.stopping || !this.snapshots.isUnsaved(document)) return Promise.resolve();
    if (!this.failures.has(document.name)) this.schedule(document);
    return Promise.reject(new Error(""));
  }

  async onStateless({ connection, document, payload }: onStatelessPayload): Promise<void> {
    const { id } = sessionOf(connection);
    const flush = flushOf(payload);
    if (!flush || this.flushing.has(id)) return;
    this.flushing.add(id);
    try {
      await this.saveNow(document);
      if (this.failures.has(document.name)) return;
      const snapshotVersion = this.snapshots.versionOf(document);
      const at = new Date().toISOString();
      tell(connection, { type: "saved", data: { snapshotVersion, at, ...flush } });
    } finally {
      this.flushing.delete(id);
    }
  }

  /** Resolves when the snapshot is stored, or has failed. */
  async saveNow(document: Document): Promise<void> {
    await this.hocuspocus.storeDocumentHooks(document, this.payloadFor(document), true);
  }

  /** For when the log gets long. Does nothing while a snapshot is under way or keeps failing. */
  saveSoon(document: Document): void {
    const { name } = document;
    if (this.saving.has(name) || this.failures.has(name)) return;
    this.saving.add(name);
    void this.saveNow(document).finally(() => this.saving.delete(name));
  }

  /** The document is deleted, so what is left of it can go. */
  async discard(document: Document): Promise<void> {
    this.settle(document.name);
    this.snapshots.forget(document);
    await this.log.drop(document.name).catch((error: unknown) => {
      // The rescue finds it.
      this.logger.warn({ documentId: document.name, error: String(error) }, "could not drop a log");
    });
  }

  /** From here on, a document may go without a snapshot: the log has what is missing. */
  async stop(): Promise<void> {
    this.stopping = true;
    this.timers.forEach(clearInterval);
    for (const it of this.failures.values()) clearTimeout(it.again);
    await Promise.all(this.rooms.all().map((it) => this.saveNow(it)));
  }

  private async store(document: Document): Promise<void> {
    const documentId = document.name;
    try {
      const saved = await this.snapshots.store(documentId, document);
      this.settle(documentId);
      if (!saved) return;
      const { snapshotVersion, stateBytes: bytes } = saved;
      const at = new Date().toISOString();
      this.rooms.announce(document, { type: "saved", data: { snapshotVersion, at } });
      if (isLarge(bytes)) {
        const data = { bytes, softLimit: SOFT_LIMIT_BYTES };
        this.rooms.announce(document, { type: "size.warning", data });
      }
    } catch (error) {
      if (error instanceof DocumentGone) {
        await this.discard(document);
        for (const it of document.getConnections()) end(it, CloseCode.DocumentDeleted);
        return;
      }
      this.failed(document, error);
    }
  }

  private failed(document: Document, error: unknown) {
    snapshotFailures.add(1);
    const { name } = document;
    const count = (this.failures.get(name)?.count ?? 0) + 1;
    this.logger.error({ documentId: name, count, error: String(error) }, "could not save");
    clearTimeout(this.failures.get(name)?.again);
    const again = setTimeout(() => void this.saveNow(document), retryDelay(count));
    this.failures.set(name, { count, again });
    if (this.stopping) clearTimeout(again);
  }

  private settle(documentId: string) {
    clearTimeout(this.failures.get(documentId)?.again);
    this.failures.delete(documentId);
  }

  private schedule(document: Document) {
    void this.hocuspocus.storeDocumentHooks(document, this.payloadFor(document));
  }

  private payloadFor(document: Document): onStoreDocumentPayload<Context> {
    return {
      instance: this.hocuspocus,
      clientsCount: document.getConnectionsCount(),
      document,
      documentName: document.name,
      lastContext: {} as Context,
      lastTransactionOrigin: FROM_ELSEWHERE,
    };
  }

  /** What a crashed pod left in the log of a document that is open here: nobody else stores it. */
  private async sweep(maxAgeMs: number) {
    try {
      const open = this.rooms.all();
      if (open.length === 0) return;
      const oldest = await this.log.oldest(open.map((it) => it.name));
      for (const it of open) {
        const id = oldest.get(it.name);
        if (!id || ageOf(id, Date.now()) < maxAgeMs) continue;
        this.snapshots.foundUnsaved(it, id);
        this.saveSoon(it);
      }
    } catch (error) {
      this.logger.warn({ error: String(error) }, "could not check the logs");
    }
  }

  /**
   * What a crashed pod left in the log of a document that nobody opens again. Redis would delete it
   * after a week. Two pods can do this at the same time: that only costs a conflict.
   */
  private async rescue(maxAgeMs: number) {
    try {
      const closed: string[] = [];
      for await (const it of this.log.documents()) if (!this.rooms.get(it)) closed.push(it);
      if (closed.length === 0) return;
      for (const [documentId, id] of await this.log.oldest(closed)) {
        if (this.stopping) return;
        if (!id || ageOf(id, Date.now()) < maxAgeMs) continue;
        this.logger.info({ documentId }, "storing what was left in the log");
        await this.rescueOne(documentId);
      }
    } catch (error) {
      this.logger.warn({ error: String(error) }, "could not rescue what was left in the logs");
    }
  }

  private async rescueOne(documentId: string) {
    try {
      const connection = await this.hocuspocus.openDirectConnection(documentId);
      await connection.disconnect();
    } catch (error) {
      if (!(error instanceof Refusal) || error.code !== CloseCode.DocumentDeleted) throw error;
      await this.log.drop(documentId);
    }
  }
}

class Slots {
  private readonly waiting: (() => void)[] = [];

  constructor(private free: number) {}

  async run(work: () => Promise<void>): Promise<void> {
    if (this.free > 0) this.free--;
    else await new Promise<void>((resolve) => this.waiting.push(resolve));
    try {
      await work();
    } finally {
      const next = this.waiting.shift();
      if (next) next();
      else this.free++;
    }
  }
}
