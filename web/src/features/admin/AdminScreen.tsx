import type { Workspace } from "@collab/api-client";
import { Navigate, Route, Routes } from "react-router";
import { useCurrentWorkspace } from "@/features/workspaces";
import { Notice, TabbedPage } from "@/shared/ui";
import { AuditTab } from "./AuditTab";
import { CanvasTab } from "./CanvasTab";
import { GeneralTab } from "./GeneralTab";
import { InvitationsTab } from "./InvitationsTab";
import { LegalHoldTab } from "./LegalHoldTab";
import { MembersTab } from "./MembersTab";

export function AdminScreen() {
  const workspace = useCurrentWorkspace();
  if (!workspace) return null;
  // The server checks this too; here it saves the user a page full of errors.
  return workspace.role === "OWNER" || workspace.role === "ADMIN" ? (
    <Tabs key={workspace.id} workspace={workspace} />
  ) : (
    <Notice title="Only for admins of this workspace" />
  );
}

function Tabs({ workspace }: { workspace: Workspace }) {
  const base = `/w/${workspace.slug}/admin`;
  const isOwner = workspace.role === "OWNER";
  return (
    <TabbedPage
      title={`Manage ${workspace.name}`}
      tabs={[
        { to: `${base}/members`, label: "Members" },
        { to: `${base}/invitations`, label: "Invitations" },
        { to: `${base}/general`, label: "General" },
        { to: `${base}/canvas`, label: "Canvases" },
        ...(isOwner ? [{ to: `${base}/legal-hold`, label: "Legal hold" }] : []),
        { to: `${base}/audit`, label: "Audit log" },
      ]}
    >
      <Routes>
        <Route path="members" element={<MembersTab workspace={workspace} />} />
        <Route path="invitations" element={<InvitationsTab workspace={workspace} />} />
        <Route path="general" element={<GeneralTab workspace={workspace} />} />
        <Route path="canvas" element={<CanvasTab workspace={workspace} />} />
        {isOwner && <Route path="legal-hold" element={<LegalHoldTab workspace={workspace} />} />}
        <Route path="audit" element={<AuditTab workspace={workspace} />} />
        <Route path="*" element={<Navigate to={`${base}/members`} replace />} />
      </Routes>
    </TabbedPage>
  );
}
