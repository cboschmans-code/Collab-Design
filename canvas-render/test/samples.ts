import {
  addPage,
  createNode,
  ensurePage,
  FIRST_PAGE,
  initDocument,
  type NewNode,
} from "@collab/canvas-model";
import { once } from "node:events";
import { createServer, type ServerResponse } from "node:http";
import type { AddressInfo } from "node:net";
import * as Y from "yjs";

// Nothing of ../src here: telemetry.test.ts has to start the telemetry before metrics.ts is loaded.

/** Stands in for object storage. */
export async function startStorage(answer: (path: string, response: ServerResponse) => void) {
  const server = createServer((request, response) => answer(request.url ?? "", response));
  server.listen(0);
  await once(server, "listening");
  return {
    url: `http://localhost:${(server.address() as AddressInfo).port}`,
    close: () => server.close().closeAllConnections(),
  };
}

/** A document with two pages, `page-1` and the one whose id this returns. */
export function canvas(draw: (add: (node: Partial<NewNode>) => string, second: string) => void) {
  const doc = new Y.Doc();
  initDocument(doc);
  ensurePage(doc);
  const second = addPage(doc, "Second");
  draw((node) => {
    const place = { pageId: FIRST_PAGE, parentId: null, x: 0, y: 0, width: 100, height: 100 };
    return createNode(doc, { type: "rect", ...place, ...node } as NewNode);
  }, second);
  return { snapshot: Buffer.from(Y.encodeStateAsUpdate(doc)).toString("base64"), second, doc };
}
