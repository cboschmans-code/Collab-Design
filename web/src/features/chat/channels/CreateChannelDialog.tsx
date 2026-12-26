import type { User, Workspace } from "@collab/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { useNavigate } from "react-router";
import { z } from "zod";
import { PeoplePicker } from "@/features/workspaces";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { Button, Field, Modal } from "@/shared/ui";
import { useCreateChannel } from "../queries";

const schema = z.object({
  name: z.string().regex(/^[a-z0-9_-]{1,80}$/, "Use 1 to 80 characters: a–z, 0–9, - and _."),
  topic: z.string().trim().max(250, "Use at most 250 characters."),
  isPrivate: z.boolean(),
});

export function CreateChannelDialog({
  workspace,
  onClose,
}: {
  workspace: Workspace;
  onClose: () => void;
}) {
  const create = useCreateChannel(workspace.id);
  const navigate = useNavigate();
  const me = useMe();
  const [people, setPeople] = useState<User[]>([]);
  const { register, handleSubmit, setError, formState } = useForm({
    resolver: zodResolver(schema),
    defaultValues: { name: "", topic: "", isPrivate: false },
  });
  const { errors, isSubmitting } = formState;

  const submit = handleSubmit(async ({ name, topic, isPrivate }) => {
    try {
      const channel = await create.mutateAsync({
        name,
        visibility: isPrivate ? "PRIVATE" : "PUBLIC",
        memberIds: people.map((it) => it.id),
        ...(topic && { topic }),
      });
      onClose();
      await navigate(`/w/${workspace.slug}/c/${channel.id}`);
    } catch (error) {
      setError("name", { message: errorText(error) });
    }
  });

  return (
    <Modal title="Create a channel" onClose={onClose}>
      <form className="flex flex-col gap-4" onSubmit={(event) => void submit(event)} noValidate>
        <Field
          label="Name"
          autoFocus
          autoComplete="off"
          placeholder="design-review"
          error={errors.name?.message}
          {...register("name", {
            // What people type for a name is almost right: "Design Review".
            setValueAs: (value: string) => value.trim().toLowerCase().replace(/\s+/g, "-"),
          })}
        />
        <Field
          label="Topic (optional)"
          autoComplete="off"
          error={errors.topic?.message}
          {...register("topic")}
        />
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" {...register("isPrivate")} />
          Private: only for people who are added
        </label>
        <fieldset className="flex flex-col gap-1">
          <legend className="mb-1 text-sm font-medium">Add people (optional)</legend>
          <PeoplePicker
            workspaceId={workspace.id}
            chosen={people}
            onChange={setPeople}
            exclude={[me.id]}
            max={200}
          />
        </fieldset>
        <Button type="submit" look="primary" className="self-end" disabled={isSubmitting}>
          Create
        </Button>
      </form>
    </Modal>
  );
}
