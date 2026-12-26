import type { CanvasGrant, CanvasRole, User, Workspace } from "@collab/api-client";
import { Building2, Hash } from "lucide-react";
import { type ReactNode, useState } from "react";
import { useNamedChannels } from "@/features/chat";
import { PeoplePicker } from "@/features/workspaces";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { Button, Modal, SelectField, toast } from "@/shared/ui";
import { UserAvatar, useUserName } from "@/shared/users";
import {
  type GrantSubject,
  isSame,
  useCanvasDocument,
  useGrants,
  useShare,
  useTransferOwnership,
} from "./sharingQueries";

const MAX_AT_ONCE = 20;
const ROLES: [CanvasRole, string][] = [
  ["VIEWER", "Can view"],
  ["EDITOR", "Can edit"],
];
const NO_ACCESS = "";

export function ShareDialog({
  documentId,
  workspace,
  onClose,
}: {
  documentId: string;
  workspace: Workspace;
  onClose: () => void;
}) {
  const { data: document } = useCanvasDocument(documentId);
  const { data: grants, isError } = useGrants(documentId);
  const share = useShare(documentId);
  const mayShare = document?.canShare ?? false;
  const change = (subjects: GrantSubject[], role: CanvasRole | null) =>
    share.mutate({ subjects, role }, { onError: (error) => toast(errorText(error)) });

  const everyone: GrantSubject = { subjectType: "WORKSPACE", subjectId: workspace.id };
  const others = (grants ?? []).filter((it) => it.subjectType !== "WORKSPACE");
  const link = `${location.origin}/w/${workspace.slug}/canvas/${documentId}`;
  const copy = () =>
    navigator.clipboard.writeText(link).then(
      () => toast("The link is copied. It works for who has access."),
      () => toast("Your browser did not let us copy the link."),
    );

  return (
    <Modal title="Share this canvas" onClose={onClose}>
      {isError && <p className="text-sm text-red-700">We could not load who has access.</p>}
      {mayShare && grants && (
        <AddAccess
          workspace={workspace}
          grants={grants}
          ownerId={document?.ownerId ?? ""}
          onAdd={(subjects, role) => share.mutateAsync({ subjects, role })}
        />
      )}
      {document && grants && (
        <section>
          <h3 className="mb-1 text-sm font-medium">Who has access</h3>
          <ul className="flex max-h-60 flex-col overflow-y-auto">
            <Row
              icon={<UserAvatar id={document.ownerId} size={24} />}
              text={<Name id={document.ownerId} />}
            >
              <span className="text-sm text-slate-500">Owner</span>
            </Row>
            <Row icon={<Building2 size={20} />} text="Everyone here, except guests">
              <RoleSelect
                label="Access for everyone"
                role={grants.find((it) => isSame(it, everyone))?.role ?? null}
                disabled={!mayShare || share.isPending}
                onChange={(role) => change([everyone], role)}
              />
            </Row>
            {others.map((it) => (
              <GrantRow
                key={`${it.subjectType} ${it.subjectId}`}
                grant={it}
                workspace={workspace}
                documentId={documentId}
                ownerId={document.ownerId}
                disabled={!mayShare || share.isPending}
                onChange={(role) => change([it], role)}
              />
            ))}
          </ul>
        </section>
      )}
      <Button className="self-start" onClick={() => void copy()}>
        Copy link
      </Button>
    </Modal>
  );
}

function Row({ icon, text, children }: { icon: ReactNode; text: ReactNode; children: ReactNode }) {
  return (
    <li className="flex items-center gap-2 py-1 text-sm">
      <span className="flex w-6 shrink-0 justify-center text-slate-500">{icon}</span>
      <span className="min-w-0 flex-1 truncate">{text}</span>
      {children}
    </li>
  );
}

function Name({ id }: { id: string }) {
  const name = useUserName(id);
  return useMe().id === id ? `${name} (you)` : name;
}

function GrantRow({
  grant,
  workspace,
  documentId,
  ownerId,
  disabled,
  onChange,
}: {
  grant: CanvasGrant;
  workspace: Workspace;
  documentId: string;
  ownerId: string;
  disabled: boolean;
  onChange: (role: CanvasRole | null) => void;
}) {
  const me = useMe();
  const { subjectType, subjectId, role } = grant;
  const isUser = subjectType === "USER";
  // The server gives no name for a direct message, but we know our own.
  const known = useNamedChannels(workspace.id).find((it) => it.channel.id === subjectId)?.name;
  const channel = grant.name ?? known ?? "A channel that you cannot see";
  const userName = useUserName(isUser ? subjectId : me.id);
  const transfer = useTransferOwnership(documentId);
  const [isAsking, setAsking] = useState(false);
  return (
    <Row
      icon={isUser ? <UserAvatar id={subjectId} size={24} /> : <Hash size={18} />}
      text={isUser ? <Name id={subjectId} /> : channel}
    >
      {isUser && ownerId === me.id && (
        <button
          type="button"
          className="text-xs text-accent hover:underline"
          onClick={() => setAsking(true)}
        >
          Make owner
        </button>
      )}
      <RoleSelect
        label={`Access for ${isUser ? userName : channel}`}
        role={role}
        // One wrong click, and one could not get back in.
        disabled={disabled || (isUser && subjectId === me.id)}
        onChange={onChange}
      />
      {isAsking && (
        <Modal title={`Make ${userName} the owner?`} onClose={() => setAsking(false)}>
          <p>You can still edit this canvas, but only the new owner can delete it or pass it on.</p>
          <Button
            look="primary"
            className="self-end"
            disabled={transfer.isPending}
            onClick={() =>
              transfer.mutate(subjectId, {
                onSuccess: () => setAsking(false),
                onError: (error) => toast(errorText(error)),
              })
            }
          >
            Make owner
          </Button>
        </Modal>
      )}
    </Row>
  );
}

function RoleSelect({
  label,
  role,
  disabled,
  onChange,
}: {
  label: string;
  role: CanvasRole | null;
  disabled: boolean;
  onChange: (role: CanvasRole | null) => void;
}) {
  return (
    <select
      aria-label={label}
      value={role ?? NO_ACCESS}
      disabled={disabled}
      onChange={(event) => onChange((event.target.value || null) as CanvasRole | null)}
      className="rounded border border-slate-300 bg-white px-1.5 py-1 text-sm disabled:opacity-60"
    >
      {ROLES.map(([value, text]) => (
        <option key={value} value={value}>
          {text}
        </option>
      ))}
      <option value={NO_ACCESS}>No access</option>
    </select>
  );
}

function AddAccess({
  workspace,
  grants,
  ownerId,
  onAdd,
}: {
  workspace: Workspace;
  grants: CanvasGrant[];
  ownerId: string;
  onAdd: (subjects: GrantSubject[], role: CanvasRole) => Promise<unknown>;
}) {
  const [people, setPeople] = useState<User[]>([]);
  const [channelId, setChannelId] = useState("");
  const [role, setRole] = useState<CanvasRole>("VIEWER");
  const [isAdding, setAdding] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const has = (id: string) => grants.some((it) => it.subjectId === id);
  const channels = useNamedChannels(workspace.id).filter(
    ({ channel }) => channel.kind !== "DM" && !channel.archived && !has(channel.id),
  );
  const subjects: GrantSubject[] = [
    ...people.map((it) => ({ subjectType: "USER" as const, subjectId: it.id })),
    ...(channelId ? [{ subjectType: "CHANNEL" as const, subjectId: channelId }] : []),
  ];

  async function add() {
    setAdding(true);
    setError(null);
    try {
      await onAdd(subjects, role);
      setPeople([]);
      setChannelId("");
    } catch (it) {
      setError(it);
    } finally {
      setAdding(false);
    }
  }

  return (
    <section className="flex flex-col gap-3 border-b border-slate-200 pb-4">
      <PeoplePicker
        workspaceId={workspace.id}
        chosen={people}
        onChange={setPeople}
        exclude={[ownerId, ...grants.map((it) => it.subjectId)]}
        max={MAX_AT_ONCE}
      />
      {channels.length > 0 && (
        <SelectField
          label="A channel"
          hint="Everyone in the channel gets access, also who joins later. Guests do not."
          value={channelId}
          onChange={(event) => setChannelId(event.target.value)}
        >
          <option value="">None</option>
          {channels.map(({ channel, name }) => (
            <option key={channel.id} value={channel.id}>
              #{name}
            </option>
          ))}
        </SelectField>
      )}
      <div className="flex items-end justify-between gap-2">
        <SelectField
          label="They"
          value={role}
          onChange={(event) => setRole(event.target.value as CanvasRole)}
        >
          {ROLES.map(([value, text]) => (
            <option key={value} value={value}>
              {text.toLowerCase()}
            </option>
          ))}
        </SelectField>
        <Button
          look="primary"
          disabled={subjects.length === 0 || isAdding}
          onClick={() => void add()}
        >
          Share
        </Button>
      </div>
      {error !== null && (
        <p role="alert" className="text-sm text-red-700">
          {errorText(error)}
        </p>
      )}
    </section>
  );
}
