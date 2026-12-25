import type { AccessDecision } from "../domain/access.js";

export interface VerifiedToken {
  userId: string;
  name: string;
  /** Seconds since the epoch. */
  expiresAt: number;
}

export interface TokenVerifier {
  verify(token: string): Promise<VerifiedToken>;
}

export interface StoredState {
  state: Uint8Array;
  snapshotVersion: number;
}

/** The Canvas module's internal API (contracts/openapi/canvas-internal.yaml). */
export interface CanvasApi {
  resolveAccess(
    documentId: string,
    userId: string,
  ): Promise<AccessDecision & { workspaceId: string | null }>;
  loadState(documentId: string): Promise<StoredState>;
}

/** The durability point: an update is appended here before it is applied or relayed. */
export interface UpdateLog {
  append(documentId: string, connectionId: string, update: Uint8Array): Promise<string>;
  read(documentId: string): Promise<{ id: string; update: Uint8Array }[]>;
  trimThrough(documentId: string, id: string): Promise<void>;
}
