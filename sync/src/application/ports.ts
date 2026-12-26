import type { AccessDecision, AccessLevel } from "../domain/access.js";
import type { Seat } from "../domain/session.js";

export interface VerifiedToken {
  userId: string;
  name: string;
  /** Seconds since the epoch. */
  expiresAt: number;
}

/** Something we depend on does not answer. Trying again later can help. */
export class Unavailable extends Error {}

/** Canvas does not know the document (any more). */
export class DocumentGone extends Error {}

export interface TokenVerifier {
  /** Null for a token that is not valid. Throws Unavailable without the keys to check it. */
  verify(token: string): Promise<VerifiedToken | null>;
}

export interface StoredState {
  state: Uint8Array;
  snapshotVersion: number;
}

export interface NewSnapshot {
  state: Uint8Array;
  /** Null when it could not be built. */
  projection: string | null;
  baseVersion: number;
  editorIds: string[];
  yjsVersion: string;
  streamId: string;
}

/** The Canvas module's internal API (contracts/openapi/canvas-internal.yaml). */
export interface CanvasApi {
  resolveAccess(
    documentId: string,
    userId: string,
  ): Promise<AccessDecision & { workspaceId: string | null }>;
  resolveAccessOfUsers(documentId: string, userIds: string[]): Promise<Map<string, AccessLevel>>;
  loadState(documentId: string): Promise<StoredState>;
  /** The version it got, or "conflict" when the base is not the latest version. */
  storeSnapshot(documentId: string, snapshot: NewSnapshot): Promise<number | "conflict">;
  /** False while so many calls fail that new ones are not even tried. */
  isUp(): boolean;
}

export interface LogEntry {
  id: string;
  update: Uint8Array;
  editorId: string;
}

/** The durability point: an update is appended here before it is applied or relayed. */
export interface UpdateLog {
  /** Also passes the update on to the other pods, but only when it is in the log. */
  append(
    documentId: string,
    editorId: string,
    update: Uint8Array,
  ): Promise<{ id: string; entries: number }>;
  read(documentId: string): Promise<LogEntry[]>;
  /** The id of the oldest entry of each document, or null for an empty log. */
  oldest(documentIds: string[]): Promise<Map<string, string | null>>;
  trimThrough(documentId: string, id: string): Promise<void>;
  drop(documentId: string): Promise<void>;
  /** The documents that have a log, open somewhere or not. */
  documents(): AsyncIterable<string>;
}

export interface SeatHolder {
  documentId: string;
  id: string;
  seat: Seat;
}

/** Counts who has a document open, over all pods. */
export interface Seats {
  /** Takes a seat, or gives false when all of them are taken. */
  take(holder: SeatHolder, max: number): Promise<boolean>;
  release(holder: SeatHolder): Promise<void>;
  /** A seat that is not renewed is free again after a minute, such as after a crash. */
  renew(holders: SeatHolder[]): Promise<void>;
}

/** What Canvas and Auth tell all sync pods. */
export type ControlMessage =
  | { type: "permissions-changed"; documentId: string; userIds: string[] | null }
  /** Without a user: everyone, because the workspace was deleted. */
  | { type: "access-changed"; userId: string | null; workspaceId: string }
  | { type: "document-event"; event: string; documentId: string; data: Record<string, unknown> }
  | { type: "collaboration-changed"; workspaceId: string; enabled: boolean };

export interface Logger {
  info(context: object, message: string): void;
  warn(context: object, message: string): void;
  error(context: object, message: string): void;
}
