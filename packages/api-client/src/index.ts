import createClient, { type ClientOptions, type Middleware } from "openapi-fetch";
import type { components as Assets, paths as AssetsPaths } from "./generated/assets.js";
import type { components as Auth, paths as AuthPaths } from "./generated/auth.js";
import type { components as Canvas, paths as CanvasPaths } from "./generated/canvas.js";
import type { components as Messaging, paths as MessagingPaths } from "./generated/messaging.js";
import type { components as Worker, paths as WorkerPaths } from "./generated/worker.js";

export type { Middleware };

export type AccessToken = Auth["schemas"]["AccessToken"];
export type SignedInUser = Auth["schemas"]["SignedInUser"];
export type User = Auth["schemas"]["User"];
export type Member = Auth["schemas"]["Member"];
export type Workspace = Auth["schemas"]["Workspace"];
export type WorkspaceRole = Auth["schemas"]["WorkspaceRole"];
export type Session = Auth["schemas"]["Session"];
export type Invitation = Auth["schemas"]["Invitation"];
export type AuditEntry = Auth["schemas"]["AuditEntry"];
export type Asset = Assets["schemas"]["Asset"];
export type AssetOwnerType = Assets["schemas"]["OwnerType"];
export type CanvasDocument = Canvas["schemas"]["Document"];
export type CanvasSummary = Canvas["schemas"]["DocumentSummary"];
export type CanvasGrant = Canvas["schemas"]["Grant"];
export type CanvasRole = Canvas["schemas"]["GrantRole"];
export type CanvasVersion = Canvas["schemas"]["Version"];
export type CanvasThread = Canvas["schemas"]["CommentThread"];
export type CanvasComment = Canvas["schemas"]["Comment"];
export type CanvasExport = Canvas["schemas"]["Export"];
export type NewCanvasExport = Canvas["schemas"]["NewExport"];
export type SearchHit = Worker["schemas"]["SearchHit"];
export type SearchKind = Worker["schemas"]["SearchKind"];
export type Notification = Worker["schemas"]["Notification"];
export type NotificationPage = Worker["schemas"]["NotificationPage"];
export type NotificationSettings = Worker["schemas"]["NotificationSettings"];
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
