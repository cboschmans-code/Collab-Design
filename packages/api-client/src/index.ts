import createClient, { type ClientOptions, type Middleware } from "openapi-fetch";
import type { paths as AssetsPaths } from "./generated/assets.js";
import type { components as Auth, paths as AuthPaths } from "./generated/auth.js";
import type { paths as CanvasPaths } from "./generated/canvas.js";
import type { components as Messaging, paths as MessagingPaths } from "./generated/messaging.js";
import type { paths as WorkerPaths } from "./generated/worker.js";

export type { Middleware };

export type AccessToken = Auth["schemas"]["AccessToken"];
export type SignedInUser = Auth["schemas"]["SignedInUser"];
export type User = Auth["schemas"]["User"];
export type Member = Auth["schemas"]["Member"];
export type Workspace = Auth["schemas"]["Workspace"];
export type WorkspaceRole = Auth["schemas"]["WorkspaceRole"];
export type Channel = Messaging["schemas"]["Channel"];
export type ChannelMember = Messaging["schemas"]["ChannelMember"];
export type Message = Messaging["schemas"]["Message"];
export type MessagePage = Messaging["schemas"]["MessagePage"];
export type Reaction = Messaging["schemas"]["Reaction"];
export type ReplyList = Messaging["schemas"]["ReplyList"];
export type PresenceStatus = Messaging["schemas"]["Presence"]["status"];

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
