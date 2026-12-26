import { Redis } from "ioredis";
import { REDIS_OPTIONS } from "../../src/adapters/redis.js";
import type { Logger } from "../../src/application/ports.js";
import { type Config, loadConfig } from "../../src/config.js";
import { type Intervals, startSync, type SyncService } from "../../src/service.js";
import { environment } from "./environment.js";

export interface PodOptions {
  config?: Partial<Record<keyof Config, string>>;
  intervals?: Partial<Intervals>;
  redis?: { host: string; port: number; db?: number };
}

const SILENT: Logger = { info: () => undefined, warn: () => undefined, error: () => undefined };
const LOUD: Logger = { info: console.log, warn: console.warn, error: console.error };

export const startPod = (canvasUrl: string, options: Required<PodOptions>): Promise<SyncService> =>
  startSync(
    loadConfig(environment(canvasUrl, options.config)),
    () => new Redis({ ...REDIS_OPTIONS, ...options.redis }),
    process.env["VERBOSE"] ? LOUD : SILENT,
    { intervals: options.intervals },
  );
