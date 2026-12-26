/** One sync pod as a process of its own, to kill it, or to see its telemetry. Starts as main.ts. */
import { loadConfig } from "../../src/config.js";
import { start } from "../../src/start.js";
import { environment } from "./environment.js";
import type { PodOptions } from "./pods.js";

const { canvasUrl, options } = JSON.parse(process.env["POD"] ?? "{}") as {
  canvasUrl: string;
  options: Required<PodOptions>;
};
const { service } = await start(loadConfig(environment(canvasUrl, options.config)), {
  intervals: options.intervals,
  connect: async () => {
    const { Redis } = await import("ioredis");
    const { REDIS_OPTIONS } = await import("../../src/adapters/redis.js");
    return () => new Redis({ ...REDIS_OPTIONS, ...options.redis });
  },
});
process.send?.({ port: service.port });
