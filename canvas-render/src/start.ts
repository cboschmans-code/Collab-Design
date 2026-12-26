import { startTelemetry, type Telemetry } from "@collab/node-telemetry";
import type { Config } from "./config.js";

export interface Service {
  port: number;
  telemetry: Telemetry;
  /** Resolves when what was asked before is answered. */
  stop(): Promise<void>;
}

/**
 * Starts the telemetry and then the service. Import nothing here, or in main.ts, that leads to
 * metrics.ts, except as a type: metrics that are made before the telemetry starts go nowhere.
 */
export async function start(config: Config): Promise<Service> {
  // Without spans of the downloads: the address of a picture gives access to it.
  const telemetry = startTelemetry({
    name: config.OTEL_SERVICE_NAME,
    isExporting: config.COLLAB_OTLP_ENABLED,
    logLevel: config.LOG_LEVEL,
  });
  const [{ Renderer }, { HttpServer }] = await Promise.all([
    import("./renderer.js"),
    import("./http.js"),
  ]);
  const renderer = await Renderer.start(config, telemetry.log);
  const server = new HttpServer(renderer, config, telemetry);
  const port = await server.listen();
  return {
    port,
    telemetry,
    async stop() {
      await server.close();
      await renderer.close();
      await telemetry.stop();
    },
  };
}
