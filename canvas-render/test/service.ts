import {
  addPage,
  createNode,
  ensurePage,
  FIRST_PAGE,
  initDocument,
  type NewNode,
} from "@collab/canvas-model";
import { once } from "node:events";
import { readdirSync, readFileSync } from "node:fs";
import { createServer, type ServerResponse } from "node:http";
import type { AddressInfo } from "node:net";
import { fileURLToPath } from "node:url";
import { pino } from "pino";
import { type Browser, chromium, type Page } from "playwright-core";
import * as Y from "yjs";
import { loadConfig } from "../src/config.js";
import { HttpServer } from "../src/http.js";
import { Renderer } from "../src/renderer.js";

const LOG = pino({ level: process.env["VERBOSE"] ? "debug" : "silent" });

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

export async function startService(env: Record<string, string>) {
  const PAGE_DIR = fileURLToPath(new URL("../../web/build/render", import.meta.url));
  const config = loadConfig({ PORT: "0", PAGE_DIR, ...env });
  const renderer = await Renderer.start(config, LOG);
  const server = new HttpServer(renderer, config, LOG);
  const url = `http://localhost:${await server.listen()}`;
  return {
    url,
    render: (body: object, signal?: AbortSignal) =>
      fetch(`${url}/render`, {
        method: "POST",
        body: JSON.stringify({ format: "png", ...body }),
        ...(signal && { signal }),
      }),
    async close() {
      await server.close();
      await renderer.close();
    },
  };
}

/** The processes that draw for the browsers of this machine. */
export function graphicsProcesses(): number[] {
  return readdirSync("/proc")
    .filter((it) => /^\d+$/.test(it))
    .filter((it) => {
      try {
        return readFileSync(`/proc/${it}/cmdline`, "utf8").includes("--type=gpu-process");
      } catch {
        return false; // It has just ended.
      }
    })
    .map(Number);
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

/** Reads pictures, in a browser of its own. */
export class Eyes {
  private constructor(
    private readonly browser: Browser,
    private readonly page: Page,
  ) {}

  static async open() {
    const browser = await chromium.launch();
    return new Eyes(browser, await browser.newPage());
  }

  /** The size, and the colours at some points, as `#rrggbb`. */
  async see(png: Buffer, points: Record<string, [x: number, y: number]> = {}) {
    return this.page.evaluate(
      async ([data, places]) => {
        const picture = await createImageBitmap(await (await fetch(data)).blob());
        const { width, height } = picture;
        const pen = new OffscreenCanvas(width, height).getContext("2d");
        if (!pen) throw new Error("No canvas");
        pen.drawImage(picture, 0, 0);
        const colours = Object.entries(places).map(([name, [x, y]]) => {
          const [r = 0, g = 0, b = 0] = pen.getImageData(x, y, 1, 1).data;
          return [name, `#${((r << 16) | (g << 8) | b).toString(16).padStart(6, "0")}`];
        });
        return { width, height, colours: Object.fromEntries(colours) as Record<string, string> };
      },
      [`data:image/png;base64,${png.toString("base64")}`, points] as const,
    );
  }

  close() {
    return this.browser.close();
  }
}
