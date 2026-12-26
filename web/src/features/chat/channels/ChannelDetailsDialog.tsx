import type { Channel, User, Workspace } from "@collab/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { PeoplePicker } from "@/features/workspaces";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { Button, Field, Modal, toast } from "@/shared/ui";
import { UserAvatar, useUserNames } from "@/shared/users";
import {
  useAddMembers,
  useChangeChannel,
  useChannelMembers,
  useMute,
  useRemoveMember,
} from "../queries";
import { useChannelName } from "./ChannelName";
import { PresenceDot } from "./PresenceDot";

export function ChannelDetailsDialog({
  channel,
  workspace,
  onClose,
}: {
  channel: Channel;
  workspace: Workspace;
  onClose: () => void;
}) {
  const me = useMe();
  const name = useChannelName(channel);
  const isDm = channel.kind === "DM";
  const isOwner = channel.membership?.role === "OWNER";
  const isAdmin = workspace.role === "OWNER" || workspace.role === "ADMIN";
  const mayManage = !isDm && (isOwner || isAdmin);
  const mayAdd =
    !isDm && !channel.archived && (isOwner || (isAdmin && channel.visibility === "PUBLIC"));
  const { data: members } = useChannelMembers(channel.id);
  const ids = (members ?? []).map((it) => it.userId);
  const names = useUserNames(ids);
  const remove = useRemoveMember(channel.id);
  const change = useChangeChannel(channel.id);
  const mute = useMute(channel.id);
  const muted = channel.membership?.muted ?? false;
  const failed = (error: unknown) => toast(errorText(error));

  return (
    <Modal title={isDm ? name : `#${name}`} onClose={onClose}>
      {mayManage && <Settings channel={channel} />}
      {mayAdd && <AddPeople channel={channel} workspace={workspace} members={ids} />}
      <section>
        <h3 className="mb-1 text-sm font-medium">Members ({channel.memberCount})</h3>
        <ul className="max-h-60 overflow-y-auto">
          {(members ?? []).map((it, index) => (
            <li key={it.userId} className="group flex items-center gap-2 py-1 text-sm">
              <UserAvatar id={it.userId} size={24} />
              <span>{names[index]}</span>
              <PresenceDot userId={it.userId} />
              {it.role === "OWNER" && <span className="text-xs text-slate-500">Owner</span>}
              {mayManage && it.userId !== me.id && (
                <button
                  type="button"
                  className="ml-auto text-xs text-red-700 hover:underline"
                  onClick={() => remove.mutate(it.userId, { onError: failed })}
                >
                  Remove
                </button>
              )}
            </li>
          ))}
        </ul>
      </section>
      {channel.membership && muted && (
        <p className="text-sm text-slate-600">
          You muted this. You only hear of messages that mention you by name.
        </p>
      )}
      {(channel.membership || mayManage) && (
        <div className="flex justify-end gap-2 border-t border-slate-200 pt-4">
          {channel.membership && (
            <Button
              disabled={mute.isPending}
              onClick={() => mute.mutate(!muted, { onError: failed })}
            >
              {muted ? "Unmute" : "Mute"}
            </Button>
          )}
          {mayManage && (
            <Button
              onClick={() => change.mutate({ archived: !channel.archived }, { onError: failed })}
            >
              {channel.archived ? "Unarchive" : "Archive"}
            </Button>
          )}
          {!isDm && channel.membership && (
            <Button onClick={() => remove.mutate(me.id, { onError: failed, onSuccess: onClose })}>
              Leave channel
            </Button>
          )}
        </div>
      )}
    </Modal>
  );
}

const schema = z.object({
  name: z.string().regex(/^[a-z0-9_-]{1,80}$/, "Use 1 to 80 characters: a–z, 0–9, - and _."),
  topic: z.string().trim().max(250, "Use at most 250 characters."),
});

function Settings({ channel }: { channel: Channel }) {
  const change = useChangeChannel(channel.id);
  const { register, handleSubmit, setError, reset, formState } = useForm({
    resolver: zodResolver(schema),
    defaultValues: { name: channel.name ?? "", topic: channel.topic ?? "" },
  });
  const submit = handleSubmit(async (values) => {
    try {
      await change.mutateAsync(values);
      reset(values);
    } catch (error) {
      setError("name", { message: errorText(error) });
    }
  });
  return (
    <form className="flex flex-col gap-3" onSubmit={(event) => void submit(event)} noValidate>
      <Field
        label="Name"
        autoComplete="off"
        error={formState.errors.name?.message}
        {...register("name")}
      />
      <Field
        label="Topic"
        autoComplete="off"
        error={formState.errors.topic?.message}
        {...register("topic")}
      />
      {formState.isDirty && (
        <Button type="submit" look="primary" className="self-end" disabled={formState.isSubmitting}>
          Save
        </Button>
      )}
    </form>
  );
}

function AddPeople({
  channel,
  workspace,
  members,
}: {
  channel: Channel;
  workspace: Workspace;
  members: string[];
}) {
  const add = useAddMembers(channel.id);
  const [people, setPeople] = useState<User[]>([]);
  const [open, setOpen] = useState(false);
  if (!open) {
    return (
      <Button className="self-start" onClick={() => setOpen(true)}>
        Add people
      </Button>
    );
  }
  return (
    <section className="flex flex-col gap-2">
      <h3 className="text-sm font-medium">Add people</h3>
      <PeoplePicker
        workspaceId={workspace.id}
        chosen={people}
        onChange={setPeople}
        exclude={members}
        max={200}
      />
      <Button
        look="primary"
        className="self-end"
        disabled={people.length === 0 || add.isPending}
        onClick={() =>
          add.mutate(
            people.map((it) => it.id),
            {
              onSuccess: () => {
                setPeople([]);
                setOpen(false);
              },
              onError: (error) => toast(errorText(error)),
            },
          )
        }
      >
        Add
      </Button>
    </section>
  );
}
