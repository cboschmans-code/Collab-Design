import type { StoreApi } from "zustand";

/** Why a canvas closed by itself. */
export type SessionEnd =
  | "no-access"
  | "deleted"
  /** Too many people have it open. */
  | "full"
  /** Working together was turned on or off for the workspace, so it has to open the other way. */
  | "mode-changed"
  | "old-version"
  /** The server does not take what this browser has to send. */
  | "too-big"
  | "failed";

export type TransportEvent =
  | { type: "ended"; why: SessionEnd }
  /** What we have is what the server has. Comes again after each reconnect. */
  | { type: "synced" }
  | { type: "access"; access: "EDIT" | "VIEW" }
  /** All places for editors are taken, so for now one can only watch. */
  | { type: "editor-limit"; max: number }
  /** The server cannot store edits for a moment. */
  | { type: "paused" }
  | { type: "large" }
  | { type: "renamed"; title: string };

export interface TransportStatus {
  online: boolean;
  /** Every edit of ours has reached the server. */
  saved: boolean;
}

/** Brings a `Y.Doc` to the server and back. The editor does not know which way is used. */
export interface SyncTransport {
  readonly status: StoreApi<TransportStatus>;
  connect(): void;
  /** Sends what it still can. */
  disconnect(): Promise<void>;
}

export type OnTransportEvent = (event: TransportEvent) => void;
