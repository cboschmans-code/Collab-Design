import type {
  Document,
  Extension,
  onAwarenessUpdatePayload,
  onLoadDocumentPayload,
} from "@hocuspocus/server";
import { applyAwarenessUpdate, encodeAwarenessUpdate } from "y-protocols/awareness";
import * as Y from "yjs";
import { Frame, type RedisRelay } from "../adapters/redisRelay.js";
import type { Logger } from "../application/ports.js";
import type { Snapshots } from "../application/snapshots.js";
import { type Context, FROM_ELSEWHERE } from "./rooms.js";

const CATCH_UP_AGAIN_MS = 2_000;

/** Keeps the pods that have the same document open alike. Has to load before the log is read. */
export class RelayExtension implements Extension<Context> {
  readonly extensionName = "relay";
  private readonly open = new Map<string, Document>();

  constructor(
    private readonly relay: RedisRelay,
    private readonly snapshots: Snapshots,
    private readonly logger: Logger,
  ) {
    relay.whenBack(() => {
      for (const it of this.open.values()) void this.catchUp(it);
    });
  }

  async onLoadDocument({ document }: onLoadDocumentPayload<Context>): Promise<void> {
    const { name } = document;
    this.open.set(name, document);
    // Also when loading fails.
    document.once("destroy", () => {
      if (this.open.get(name) !== document) return; // someone has opened it again
      this.open.delete(name);
      void this.relay.forget(name);
    });
    await this.relay.listen(name, (kind, body) => this.receive(document, kind, body));
    this.relay.publish(name, Frame.AskAwareness, "");
  }

  onAwarenessUpdate(it: onAwarenessUpdatePayload<Context>): Promise<void> {
    const { document, added, updated, removed, transactionOrigin } = it;
    if ((transactionOrigin as { source?: string } | null)?.source !== FROM_ELSEWHERE.source) {
      this.publishAwareness(document, [...added, ...updated, ...removed]);
    }
    return Promise.resolve();
  }

  private receive(document: Document, kind: number, body: Buffer) {
    switch (kind) {
      case Frame.Update:
        Y.applyUpdate(document, body, FROM_ELSEWHERE);
        break;
      case Frame.Awareness:
        applyAwarenessUpdate(document.awareness, body, FROM_ELSEWHERE);
        break;
      case Frame.AskAwareness: {
        const clients = [...document.awareness.getStates().keys()];
        if (clients.length > 0) this.publishAwareness(document, clients);
        break;
      }
      case Frame.Stateless:
        document.broadcastStateless(body.toString());
        break;
      default: // from a newer version, while it is being rolled out
    }
  }

  private publishAwareness({ name, awareness }: Document, clients: number[]) {
    this.relay.publish(name, Frame.Awareness, encodeAwarenessUpdate(awareness, clients));
  }

  /** Redis keeps nothing for who was away, but the log and the snapshots have it. */
  private async catchUp(document: Document) {
    if (document.isDestroyed) return;
    try {
      await this.snapshots.load(document.name, document);
      this.relay.publish(document.name, Frame.AskAwareness, "");
    } catch (error) {
      this.logger.warn({ documentId: document.name, error: String(error) }, "could not catch up");
      setTimeout(() => void this.catchUp(document), CATCH_UP_AGAIN_MS).unref();
    }
  }
}
