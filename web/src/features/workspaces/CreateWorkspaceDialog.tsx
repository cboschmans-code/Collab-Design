import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";
import { useNavigate } from "react-router";
import { z } from "zod";
import { errorText } from "@/shared/api";
import { Button, Field, Modal } from "@/shared/ui";
import { useCreateWorkspace } from "./queries";
import { slugFor } from "./slugFor";

const schema = z.object({
  name: z.string().trim().min(1, "Give it a name.").max(80, "Use at most 80 characters."),
  slug: z.string().regex(/^[a-z0-9-]{3,40}$/, "Use 3 to 40 characters: a–z, 0–9 and hyphens."),
});

export function CreateWorkspaceDialog({ onClose }: { onClose: () => void }) {
  const create = useCreateWorkspace();
  const navigate = useNavigate();
  const { register, handleSubmit, setValue, setError, formState } = useForm({
    resolver: zodResolver(schema),
    defaultValues: { name: "", slug: "" },
  });
  const { errors, dirtyFields, isSubmitting } = formState;

  const submit = handleSubmit(async (values) => {
    try {
      const { slug } = await create.mutateAsync(values);
      await navigate(`/w/${slug}`);
    } catch (error) {
      setError("slug", { message: errorText(error) });
    }
  });

  return (
    <Modal title="Create a workspace" onClose={onClose}>
      <form className="flex flex-col gap-4" onSubmit={(event) => void submit(event)} noValidate>
        <Field
          label="Name"
          autoFocus
          autoComplete="off"
          error={errors.name?.message}
          {...register("name", {
            onChange: (event: { target: { value: string } }) => {
              if (!dirtyFields.slug) setValue("slug", slugFor(event.target.value));
            },
          })}
        />
        <Field
          label="Address"
          autoComplete="off"
          hint="Part of every link. It cannot change later."
          error={errors.slug?.message}
          {...register("slug")}
        />
        <Button type="submit" look="primary" className="self-end" disabled={isSubmitting}>
          Create
        </Button>
      </form>
    </Modal>
  );
}
