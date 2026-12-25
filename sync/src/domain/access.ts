import { CloseCode } from "./closeCodes.js";

export type AccessLevel = "EDIT" | "VIEW" | "NONE";

export interface AccessDecision {
  access: AccessLevel;
  collaborationEnabled: boolean;
  deleted: boolean;
}

export type Admission =
  { admitted: true; readOnly: boolean } | { admitted: false; closeCode: CloseCode };

/** Turns the Canvas module's answer into what to do with a connection. */
export function admit(decision: AccessDecision): Admission {
  if (decision.deleted) return { admitted: false, closeCode: CloseCode.DocumentDeleted };
  if (decision.access === "NONE") return { admitted: false, closeCode: CloseCode.NoAccess };
  if (!decision.collaborationEnabled) {
    return { admitted: false, closeCode: CloseCode.CollaborationOff };
  }
  return { admitted: true, readOnly: decision.access === "VIEW" };
}
