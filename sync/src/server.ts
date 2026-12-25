import { Server } from "@hocuspocus/server";
import type { Config } from "./config.js";
import { refuseEveryone } from "./hocuspocus/authExtension.js";

export function createServer(config: Config) {
  return new Server({
    name: "canvas-sync",
    port: config.PORT,
    websocketOptions: { maxPayload: config.MAX_MESSAGE_BYTES },
    quiet: true,
    stopOnSignals: false,
    extensions: [refuseEveryone],
    // Hocuspocus answers a request itself unless this hook rejects after responding.
    onRequest: ({ request, response }) => {
      const healthy = request.url === "/healthz" || request.url === "/readyz";
      response.writeHead(healthy ? 200 : 404).end(healthy ? "ok" : "");
      return Promise.reject();
    },
  });
}
