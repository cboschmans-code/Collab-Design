import { Redis } from "ioredis";
import { REDIS_OPTIONS } from "../../src/adapters/redis.js";
import type { Logger } from "../../src/application/ports.js";
import { type Config, loadConfig } from "../../src/config.js";
import { type Intervals, startSync, type SyncService } from "../../src/service.js";
import { PUBLIC_URL } from "./canvas.js";

export interface PodOptions {
  config?: Partial<Record<keyof Config, string>>;
  intervals?: Partial<Intervals>;
  redis?: { host: string; port: number; db?: number };
}

export const environment = (canvasUrl: string, changes: PodOptions["config"] = {}) => ({
  PORT: "0",
  COLLAB_PUBLIC_URL: PUBLIC_URL,
  CANVAS_API_URL: canvasUrl,
  AUTH_JWKS_URL: `${canvasUrl}/jwks`,
  AUTH_TOKEN_URL: `${canvasUrl}/token`,
  SYNC_CLIENT_ID: "canvas-sync",
  SYNC_CLIENT_SECRET: "secret",
  REDIS_SENTINELS: "unused:26379",
  REDIS_MASTER: "unused",
  SNAPSHOT_DEBOUNCE_MS: "100",
  SNAPSHOT_MAX_DEBOUNCE_MS: "300",
  ...changes,
});

const SILENT: Logger = { info: () => undefined, warn: () => undefined, error: () => undefined };
const LOUD: Logger = { info: console.log, warn: console.warn, error: console.error };

export const startPod = (canvasUrl: string, options: Required<PodOptions>): Promise<SyncService> =>
  startSync(
    loadConfig(environment(canvasUrl, options.config)),
    () => new Redis({ ...REDIS_OPTIONS, ...options.redis }),
    process.env["VERBOSE"] ? LOUD : SILENT,
    options.intervals,
  );
