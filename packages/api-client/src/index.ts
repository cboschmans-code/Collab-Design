import createClient, { type ClientOptions, type Middleware } from "openapi-fetch";
import type { paths as AssetsPaths } from "./generated/assets.js";
import type { paths as AuthPaths } from "./generated/auth.js";
import type { paths as CanvasPaths } from "./generated/canvas.js";
import type { paths as MessagingPaths } from "./generated/messaging.js";
import type { paths as WorkerPaths } from "./generated/worker.js";

export type { Middleware };

/** One client per spec, all sharing the same options and middleware. */
export function createApiClients(options: ClientOptions, ...middleware: Middleware[]) {
  const clients = {
    auth: createClient<AuthPaths>(options),
    messaging: createClient<MessagingPaths>(options),
    canvas: createClient<CanvasPaths>(options),
    assets: createClient<AssetsPaths>(options),
    worker: createClient<WorkerPaths>(options),
  };
  for (const client of Object.values(clients)) client.use(...middleware);
  return clients;
}

export type ApiClients = ReturnType<typeof createApiClients>;
