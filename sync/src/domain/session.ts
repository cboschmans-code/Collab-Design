import type { AccessLevel } from "./access.js";

/** An editor takes one of the few seats for editors. Everyone else only watches. */
export type Seat = "editor" | "viewer";

/** One person who has one document open on one connection. */
export interface Session {
  readonly id: string;
  readonly documentId: string;
  readonly userId: string;
  readonly name: string;
  workspaceId: string;
  /** What the person may do. Without a free seat, someone with EDIT can still only watch. */
  access: Exclude<AccessLevel, "NONE">;
  seat: Seat;
  /** Seconds since the epoch. */
  expiresAt: number;
}
