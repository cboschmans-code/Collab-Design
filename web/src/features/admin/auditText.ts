import type { AuditEntry } from "@collab/api-client";

/** Every action that the server records, with a name for the filter. */
export const ACTIONS: Record<string, string> = {
  MEMBER_ADDED: "Members added",
  MEMBER_REMOVED: "Members removed",
  ROLE_CHANGED: "Roles changed",
  INVITATION_SENT: "Invitations sent",
  INVITATION_REVOKED: "Invitations revoked",
  INVITATION_ACCEPTED: "Invitations accepted",
  WORKSPACE_CREATED: "Workspace created",
  WORKSPACE_RENAMED: "Workspace renamed",
  WORKSPACE_DELETED: "Workspace deleted",
  WORKSPACE_RESTORED: "Workspace restored",
  LEGAL_HOLD_SET: "Legal hold set",
  LEGAL_HOLD_LIFTED: "Legal hold lifted",
  RETENTION_PURGED: "Old data removed",
  DOCUMENT_SHARING_CHANGED: "Canvases shared",
  DOCUMENT_OWNER_CHANGED: "Canvas owners changed",
  DOCUMENT_DELETED: "Canvases deleted",
  CANVAS_COLLABORATION_CHANGED: "Editing together turned on or off",
};

/** What happened, in a sentence after the name of who did it. */
export function auditText({ action, details }: AuditEntry, target: string): string {
  const { name, from, to, reason, role, email } = details;
  const as = role ? ` as ${role.toLowerCase()}` : "";
  switch (action) {
    case "MEMBER_ADDED":
      return `added ${target}${as}`;
    case "MEMBER_REMOVED":
      return `removed ${target}`;
    case "ROLE_CHANGED":
      return `made ${target} ${to?.toLowerCase()} instead of ${from?.toLowerCase()}`;
    case "INVITATION_SENT":
      return `invited ${email}${as}`;
    case "INVITATION_REVOKED":
      return `revoked the invitation of ${email}`;
    case "INVITATION_ACCEPTED":
      return `accepted the invitation for ${email}`;
    case "WORKSPACE_CREATED":
      return `created the workspace${name ? ` ${name}` : ""}`;
    case "WORKSPACE_RENAMED":
      return `renamed the workspace from ${from} to ${to}`;
    case "WORKSPACE_DELETED":
      return "deleted the workspace";
    case "WORKSPACE_RESTORED":
      return "restored the workspace";
    case "LEGAL_HOLD_SET":
      return `set a legal hold: ${reason}`;
    case "LEGAL_HOLD_LIFTED":
      return "lifted the legal hold";
    case "DOCUMENT_SHARING_CHANGED":
      return `changed who can open canvas ${details.documentId}`;
    case "DOCUMENT_OWNER_CHANGED":
      return `changed the owner of canvas ${details.documentId}`;
    case "DOCUMENT_DELETED":
      return `deleted canvas ${details.documentId}`;
    case "CANVAS_COLLABORATION_CHANGED":
      return `turned editing together ${details.enabled === "true" ? "on" : "off"}`;
    default: {
      const values = Object.entries(details).map(([key, value]) => `${key}: ${value}`);
      return [ACTIONS[action] ?? action, ...values].join(", ");
    }
  }
}
