import { HocuspocusProvider, HocuspocusProviderWebsocket } from "@hocuspocus/provider";
import { canvasRoots } from "@collab/canvas-model";
import * as Y from "yjs";

interface Message {
  type: string;
  data: Record<string, unknown>;
}

/** Someone with a canvas open, with the client library that the web app will use. */
export class Client {
  readonly document = new Y.Doc();
  readonly socket: HocuspocusProviderWebsocket;
  readonly provider: HocuspocusProvider;
  /** The codes that the socket was closed with. */
  readonly closes: number[] = [];
  readonly refusals: string[] = [];
  readonly messages: Message[] = [];
  /** The marks that the server confirmed. */
  readonly confirmed = new Set<string>();
  private readonly waiting = new Set<string>();

  constructor(port: number, documentId: string, token: string | (() => Promise<string>)) {
    this.socket = new HocuspocusProviderWebsocket({
      url: `ws://127.0.0.1:${port}/ws/canvas`,
      delay: 50,
      minDelay: 50,
      maxDelay: 250,
    });
    this.provider = new HocuspocusProvider({
      websocketProvider: this.socket,
      name: documentId,
      document: this.document,
      token: typeof token === "string" ? token : () => token(),
      onClose: ({ event }) => this.closes.push(event.code),
      onAuthenticationFailed: ({ reason }) => this.refusals.push(reason),
      onStateless: ({ payload }) => this.messages.push(JSON.parse(payload) as Message),
      onUnsyncedChanges: ({ number }) => {
        if (number > 0) return;
        for (const it of this.waiting) this.confirmed.add(it);
        this.waiting.clear();
      },
    });
    this.provider.attach();
  }

  /** One edit that can be found back. */
  mark(id: string): void {
    this.waiting.add(id);
    this.document.getMap("marks").set(id, true);
  }

  marks(): string[] {
    return marksOf(this.document);
  }

  /** A page with one shape on it, as the editor will make it. */
  draw(): void {
    const { pages, pageOrder, nodes } = canvasRoots(this.document);
    this.document.transact(() => {
      pages.set("p1", new Y.Map([["name", "Page 1"]]));
      pageOrder.push(["p1"]);
      const node = { type: "rect", pageId: "p1", name: "Box", parentId: null, z: "a0" };
      nodes.set("n1", new Y.Map(Object.entries({ ...node, x: 0, y: 0, width: 10, height: 10 })));
    });
  }

  received(type: string): Message["data"][] {
    return this.messages.filter((it) => it.type === type).map((it) => it.data);
  }

  isSynced(): boolean {
    return this.provider.isSynced && !this.provider.hasUnsyncedChanges;
  }

  destroy(): void {
    this.provider.destroy();
    this.socket.destroy();
    this.document.destroy();
  }
}

export const marksOf = (document: Y.Doc) => [...document.getMap("marks").keys()].sort();
export const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));
