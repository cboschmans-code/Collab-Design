import { useMutation, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useRef, useState } from "react";
import { uploadFile } from "@/features/assets";
import { useWorkspaces } from "@/features/workspaces";
import { errorText, unwrap, useApi } from "@/shared/api";
import { useMe, useSession } from "@/shared/auth";
import { Button, Field, SelectField, toast } from "@/shared/ui";
import { UserAvatar, usersKeys } from "@/shared/users";

interface Profile {
  displayName?: string;
  avatarAssetId?: string;
  timezone?: string;
}

function useSaveProfile() {
  const api = useApi();
  const session = useSession();
  const me = useMe();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: Profile) => {
      await unwrap(api.auth.PATCH("/api/v1/users/me", { body }));
      // Who is signed in comes with the token, in every tab.
      await session.refresh();
      await queryClient.invalidateQueries({ queryKey: usersKeys.byId(me.id) });
    },
  });
}

export function ProfileTab() {
  const me = useMe();
  const save = useSaveProfile();
  const [name, setName] = useState(me.displayName);
  const [timezone, setTimezone] = useState(me.timezone);
  const zones = Intl.supportedValuesOf("timeZone");
  const changed = name.trim() !== me.displayName || timezone !== me.timezone;

  function submit(event: FormEvent) {
    event.preventDefault();
    save.mutate({ displayName: name.trim(), timezone }, { onSuccess: () => toast("Saved") });
  }

  return (
    <div className="flex flex-col gap-6">
      <Picture />
      <form className="flex max-w-md flex-col gap-4" onSubmit={submit}>
        <Field
          label="Name"
          autoComplete="name"
          maxLength={80}
          value={name}
          onChange={(event) => setName(event.target.value)}
        />
        <Field label="Email" value={me.email} disabled hint="Comes from your company account." />
        <SelectField
          label="Time zone"
          value={timezone}
          onChange={(event) => setTimezone(event.target.value)}
        >
          {(zones.includes(me.timezone) ? zones : [me.timezone, ...zones]).map((it) => (
            <option key={it} value={it}>
              {it.replaceAll("_", " ")}
            </option>
          ))}
        </SelectField>
        {save.isError && <p className="text-sm text-red-700">{errorText(save.error)}</p>}
        <Button
          type="submit"
          look="primary"
          className="self-start"
          disabled={!changed || !name.trim() || save.isPending}
        >
          Save
        </Button>
      </form>
    </div>
  );
}

function Picture() {
  const api = useApi();
  const me = useMe();
  const { data: workspaces } = useWorkspaces();
  const save = useSaveProfile();
  const input = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  // Files always belong to a workspace. Everyone who shares any workspace sees the picture.
  const workspaceId = workspaces?.[0]?.id;

  async function change(file: File) {
    if (!workspaceId) return;
    setBusy(true);
    try {
      const owner = { workspaceId, ownerType: "USER", ownerId: me.id } as const;
      const asset = await uploadFile(api, owner, file);
      if (asset.hasThumbnail) await save.mutateAsync({ avatarAssetId: asset.id });
      else toast("This is not a picture that we can show.");
    } catch (error) {
      toast(errorText(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="flex items-center gap-4">
      <UserAvatar id={me.id} size={72} />
      <Button disabled={busy || !workspaceId} onClick={() => input.current?.click()}>
        {busy ? "Uploading…" : "Change picture"}
      </Button>
      {workspaces?.length === 0 && (
        <p className="text-sm text-slate-600">Join a workspace first to add a picture.</p>
      )}
      <input
        ref={input}
        type="file"
        aria-label="Picture"
        accept="image/png,image/jpeg,image/gif,image/webp"
        hidden
        onChange={(event) => {
          const file = event.target.files?.[0];
          event.target.value = "";
          if (file) void change(file);
        }}
      />
    </div>
  );
}
