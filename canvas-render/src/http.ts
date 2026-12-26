import { once } from "node:events";
import { createServer, type IncomingMessage, type ServerResponse } from "node:http";
import type { AddressInfo } from "node:net";
import type { Telemetry } from "@collab/node-telemetry";
import type { Config } from "./config.js";
import { failures, renderTime, traced } from "./metrics.js";
import { Refusal, UNKNOWN } from "./refusal.js";
import type { Renderer } from "./renderer.js";
import { readRequest } from "./request.js";

const TYPES = { png: "image/png", pdf: "application/pdf" };

/** Only the Worker calls it. It has no secrets and stores nothing, so it asks for no token. */
export class HttpServer {
  readonly #server = createServer((request, response) => void this.#answer(request, response));
  #isStopping = false;

  constructor(
    private readonly renderer: Renderer,
    private readonly config: Config,
    private readonly telemetry: Pick<Telemetry, "log" | "metrics">,
  ) {}

  async listen(): Promise<number> {
    this.#server.listen(this.config.PORT);
    await once(this.#server, "listening");
    return (this.#server.address() as AddressInfo).port;
  }

  /** Resolves when what was asked before is answered. */
  async close(): Promise<void> {
    this.#isStopping = true;
    this.#server.close();
    this.#server.closeIdleConnections();
    await once(this.#server, "close");
  }

  async #answer(request: IncomingMessage, response: ServerResponse) {
    const { method, url } = request;
    if (url === "/healthz") {
      response.writeHead(200).end("ok");
    } else if (url === "/readyz") {
      const isReady = this.renderer.isReady && !this.#isStopping;
      response.writeHead(isReady ? 200 : 503).end(isReady ? "ok" : "no browser");
    } else if (url === "/render" && method === "POST") {
      await traced(request.headers, () => this.#render(request, response));
    } else if (url === "/metrics" && this.telemetry.metrics) {
      void this.telemetry.metrics(request, response);
    } else {
      response.writeHead(404).end();
    }
  }

  async #render(request: IncomingMessage, response: ServerResponse) {
    const { log } = this.telemetry;
    const started = performance.now();
    const gone = new AbortController();
    response.on("close", () => gone.abort());
    try {
      const job = readRequest(await this.#body(request), this.config.S3_ENDPOINT);
      const file = await this.renderer.render(job, gone.signal);
      response.writeHead(200, {
        "Content-Type": TYPES[job.format],
        "Content-Length": file.length,
      });
      response.end(file);
      const ms = Math.round(performance.now() - started);
      const { format, snapshot, assetUrls } = job;
      renderTime.record(ms / 1_000, { format });
      log.info(
        { format, ms, bytes: file.length, stateBytes: snapshot.length, pictures: assetUrls.size },
        "rendered",
      );
    } catch (error) {
      if (gone.signal.aborted) return;
      const known = error instanceof Refusal ? error : null;
      const code = known?.code ?? UNKNOWN;
      failures.add(1, { code });
      log[known && known.status < 500 ? "info" : "error"](
        { error: known?.message ?? String(error) },
        "not rendered",
      );
      response.writeHead(known?.status ?? 500, {
        "Content-Type": "application/json",
        // After a body that is too large, the rest of it is still on its way.
        ...(code === "REQUEST_TOO_LARGE" && { Connection: "close" }),
      });
      response.end(JSON.stringify({ code }));
    }
  }

  async #body(request: IncomingMessage): Promise<Buffer> {
    const parts: Buffer[] = [];
    let size = 0;
    for await (const part of request as AsyncIterable<Buffer>) {
      size += part.length;
      if (size > this.config.MAX_REQUEST_BYTES) throw new Refusal("REQUEST_TOO_LARGE");
      parts.push(part);
    }
    return Buffer.concat(parts);
  }
}
