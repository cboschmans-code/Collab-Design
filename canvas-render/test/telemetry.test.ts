import { once } from "node:events";
import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { buffer } from "node:stream/consumers";
import { fileURLToPath } from "node:url";
import { afterEach, expect, test, vi } from "vitest";
import { loadConfig } from "../src/config.js";
import { type Service, start } from "../src/start.js";
import { canvas, startStorage } from "./samples.js";

/** Telemetry can start only once in a process, so this file has one test, with a service of its own. */
const PAGE_DIR = fileURLToPath(new URL("../../web/build/render", import.meta.url));
const eventually = { timeout: 10_000, interval: 50 };

let service: Service | null = null;
afterEach(async () => {
  await service?.stop();
  vi.unstubAllEnvs();
});

test("sends traces, metrics and logs, without the addresses of pictures", async () => {
  const received = new Map<string, string>();
  const collector = createServer((request, response) => {
    void buffer(request).then((body) => {
      const path = request.url ?? "";
      received.set(path, (received.get(path) ?? "") + body.toString("latin1"));
      response.writeHead(200).end();
    });
  }).listen(0, "127.0.0.1");
  await once(collector, "listening");
  const storage = await startStorage((_path, response) => response.writeHead(404).end());
  const port = (collector.address() as AddressInfo).port;
  vi.stubEnv("OTEL_EXPORTER_OTLP_ENDPOINT", `http://127.0.0.1:${port}`);
  vi.stubEnv("OTEL_METRIC_EXPORT_INTERVAL", "300");
  vi.stubEnv("OTEL_METRIC_EXPORT_TIMEOUT", "300");
  vi.stubEnv("OTEL_BSP_SCHEDULE_DELAY", "100");
  vi.stubEnv("OTEL_BLRP_SCHEDULE_DELAY", "100");
  try {
    service = await start(
      loadConfig({ PORT: "0", PAGE_DIR, S3_ENDPOINT: storage.url, COLLAB_OTLP_ENABLED: "true" }),
    );
    const url = `http://127.0.0.1:${service.port}`;
    expect((await fetch(`${url}/metrics`)).status).toBe(404);
    const traceId = "0af7651916cd43dd8448eb211c80319c";
    const render = (body: object) =>
      fetch(`${url}/render`, {
        method: "POST",
        headers: { traceparent: `00-${traceId}-b7ad6b7169203331-01` },
        body: JSON.stringify({ format: "png", ...body }),
      });
    const { snapshot } = canvas((add) => add({ type: "image", assetId: "photo" } as object));
    const assetUrls = { photo: `${storage.url}/file?signature=secret` };
    expect((await render({ snapshot, assetUrls })).status).toBe(200);
    expect((await render({ snapshot: "AAAA" })).status).toBe(422);

    const bytes = Buffer.from(traceId, "hex").toString("latin1");
    // Those of the worker's trace, as text or as bytes.
    const inTrace = (path: string) => {
      const body = received.get(path) ?? "";
      return body.includes(traceId) || body.includes(bytes);
    };
    await expect.poll(() => inTrace("/v1/traces"), eventually).toBe(true);
    await expect.poll(() => received.get("/v1/logs"), eventually).toContain("not rendered");
    expect(inTrace("/v1/logs")).toBe(true);
    for (const it of ["render.seconds", "render.canvases", "UNREADABLE_SNAPSHOT"]) {
      await expect.poll(() => received.get("/v1/metrics"), eventually).toContain(it);
    }
    for (const it of received.values()) {
      expect(it).toContain("canvas-render");
      expect(it).not.toContain("signature");
    }
  } finally {
    collector.close();
    collector.closeAllConnections();
    storage.close();
  }
}, 60_000);
