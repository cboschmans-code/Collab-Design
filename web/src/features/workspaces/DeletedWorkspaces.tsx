import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { whenOf } from "@/shared/lib";
import { Button, toast } from "@/shared/ui";
import { useDeletedWorkspaces, useRestoreWorkspace } from "./queries";

/** What an owner can still bring back. Shows nothing when there is nothing. */
export function DeletedWorkspaces() {
  const { timezone } = useMe();
  const { data: deleted } = useDeletedWorkspaces();
  const restore = useRestoreWorkspace();
  if (!deleted?.length) return null;
  return (
    <section className="flex flex-col gap-2 border-t border-slate-200 pt-4">
      <h2 className="font-medium">Deleted workspaces</h2>
      <ul className="flex flex-col gap-2">
        {deleted.map((it) => (
          <li key={it.id} className="flex items-center gap-2 text-sm">
            <div className="min-w-0 flex-1">
              <p className="truncate font-medium">{it.name}</p>
              <p className="text-slate-600">
                Deleted{it.deletedBy && ` by ${it.deletedBy}`}. Erased after{" "}
                {whenOf(it.restorableUntil, timezone)}.
              </p>
            </div>
            <Button
              aria-label={`Restore ${it.name}`}
              disabled={restore.isPending}
              onClick={() =>
                restore.mutate(it.id, {
                  onSuccess: () => toast(`${it.name} is back`),
                  onError: (error) => toast(errorText(error)),
                })
              }
            >
              Restore
            </Button>
          </li>
        ))}
      </ul>
    </section>
  );
}
