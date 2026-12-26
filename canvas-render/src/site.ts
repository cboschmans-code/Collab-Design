import { readFile, readdir } from "node:fs/promises";
import { extname, join, relative, sep } from "node:path";
import type { Route } from "playwright-core";
import type { RenderRequest } from "./request.js";

/** Not a real address: every request of the page is answered here, and none leaves the browser. */
export const ORIGIN = "http://canvas.invalid";

const TYPES: Record<string, string> = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript",
  ".css": "text/css",
  ".woff2": "font/woff2",
};
const POLICY = [
  "default-src 'none'",
  "script-src 'self'",
  "style-src 'self' 'unsafe-inline'",
  "font-src 'self'",
  "connect-src 'self'",
  "img-src blob: data:",
  "worker-src blob:",
].join("; ");

type Files = ReadonlyMap<string, { body: Buffer; contentType: string }>;

/** What the page that draws can load: its own files, the document, and the pictures in it. */
export class Site {
  private constructor(private readonly files: Files) {}

  static async read(folder: string): Promise<Site> {
    const files = new Map<string, { body: Buffer; contentType: string }>();
    for (const it of await readdir(folder, { recursive: true, withFileTypes: true })) {
      if (!it.isFile()) continue;
      const file = join(it.parentPath, it.name);
      const contentType = TYPES[extname(it.name)] ?? "application/octet-stream";
      const path = `/${relative(folder, file).split(sep).join("/")}`;
      files.set(path, { body: await readFile(file), contentType });
    }
    if (!files.has("/render.html")) throw new Error(`No render.html in ${folder}`);
    return new Site(files);
  }

  /** @param signal stops downloads */
  async answer(route: Route, request: RenderRequest, signal: AbortSignal): Promise<void> {
    const { origin, pathname } = new URL(route.request().url());
    if (origin !== ORIGIN) return route.abort("accessdenied");
    if (pathname === "/snapshot") {
      return route.fulfill({ body: request.snapshot, contentType: "application/octet-stream" });
    }
    const [, assetId] = /^\/pictures\/([^/]+)$/.exec(pathname) ?? [];
    if (assetId) {
      const url = request.assetUrls.get(decodeURIComponent(assetId));
      return route.fulfill(url ? await download(url, signal) : { status: 404 });
    }
    const file = this.files.get(pathname);
    if (!file) return route.fulfill({ status: 404 });
    return route.fulfill({ ...file, headers: { "Content-Security-Policy": POLICY } });
  }
}

/** Only a 404 says that the picture is gone. Anything else may be different the next time. */
async function download(url: string, signal: AbortSignal) {
  try {
    const response = await fetch(url, { signal, redirect: "error" });
    if (!response.ok) {
      await response.body?.cancel();
      return { status: response.status === 404 ? 404 : 502 };
    }
    const body = Buffer.from(await response.arrayBuffer());
    return { body, contentType: "application/octet-stream" };
  } catch {
    return { status: 502 };
  }
}
