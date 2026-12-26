import type { WorkspaceRole } from "@collab/api-client";

export const ROLE_NAMES: Record<WorkspaceRole, string> = {
  OWNER: "Owner",
  ADMIN: "Admin",
  MEMBER: "Member",
  GUEST: "Guest",
};

/** The roles that someone may give or take. Only owners decide about owners. */
export function rolesToGive(mine: WorkspaceRole): WorkspaceRole[] {
  if (mine === "OWNER") return ["OWNER", "ADMIN", "MEMBER", "GUEST"];
  return mine === "ADMIN" ? ["ADMIN", "MEMBER", "GUEST"] : [];
}
