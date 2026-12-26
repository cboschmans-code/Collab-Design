import { PUBLIC_URL } from "./canvas.js";
import type { PodOptions } from "./pods.js";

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
