import { HocuspocusProvider, HocuspocusProviderWebsocket } from "@hocuspocus/provider";
import * as Y from "yjs";

/** Someone with a canvas open, with the client library that the web app will use. */
export class Client {
  readonly document = new Y.Doc();
  readonly nodes = this.document.getMap<Y.Map<unknown>>("nodes");
  readonly socket: HocuspocusProviderWebsocket;
  readonly provider: HocuspocusProvider;
  readonly closes: { code: number; reason: string }[] = [];
  readonly refusals: string[] = [];
  /** The edits that the server confirmed. */
  readonly acknowledged = new Set<string>();
  private readonly waiting = new Set<string>();
  token: string;

  constructor(url: string, name: string, token = "ada:EDIT") {
    this.token = token;
    this.socket = new HocuspocusProviderWebsocket({ url, delay: 50, minDelay: 50, maxDelay: 250 });
    this.provider = new HocuspocusProvider({
      websocketProvider: this.socket,
      name,
      document: this.document,
      token: () => this.token,
      onClose: ({ event }) => this.closes.push({ code: event.code, reason: event.reason }),
      onAuthenticationFailed: ({ reason }) => this.refusals.push(reason),
      onUnsyncedChanges: ({ number }) => {
        if (number > 0) return;
        for (const it of this.waiting) this.acknowledged.add(it);
        this.waiting.clear();
      },
    });
    this.provider.attach();
  }

  /** One edit that can be found back. */
  mark(id: string) {
    this.waiting.add(id);
    this.document.getMap("marks").set(id, true);
  }

  marks(): Set<string> {
    return new Set(this.document.getMap("marks").keys());
  }

  synced(): Promise<void> {
    return until(() => this.provider.isSynced && !this.provider.hasUnsyncedChanges, "synced");
  }

  destroy() {
    this.provider.destroy();
    this.socket.destroy();
    this.document.destroy();
  }
}

export async function until(condition: () => boolean, what: string, ms = 10_000): Promise<void> {
  const end = performance.now() + ms;
  while (!condition()) {
    if (performance.now() > end) throw new Error(`Waited ${ms} ms in vain: ${what}`);
    await sleep(5);
  }
}

export const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

/** A shape with the fields of the canvas data model. */
export function shape(id: string, random = Math.random): Y.Map<unknown> {
  const node = new Y.Map<unknown>();
  const values = {
    id,
    pageId: "page-1",
    parentId: null,
    type: "rect",
    name: `Rectangle ${id}`,
    x: Math.round(random() * 5_000),
    y: Math.round(random() * 5_000),
    width: 120,
    height: 80,
    rotation: 0,
    z: `a${id}`,
    opacity: 1,
    visible: true,
    locked: false,
    style: { fill: "#4f39f6", stroke: "#0f172a", strokeWidth: 1, cornerRadius: 4 },
  };
  for (const [key, value] of Object.entries(values)) node.set(key, value);
  return node;
}

/** The state of a canvas with this many shapes. */
export function canvasOf(shapes: number): Uint8Array {
  const document = new Y.Doc();
  document.transact(() => {
    const nodes = document.getMap("nodes");
    for (let it = 0; it < shapes; it++) nodes.set(`n${it}`, shape(`n${it}`));
  });
  return Y.encodeStateAsUpdate(document);
}
