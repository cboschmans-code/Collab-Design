import type { CanvasVersion } from "@collab/api-client";
import { X } from "lucide-react";
import { type FormEvent, useState } from "react";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { dateTimeOf, dayLabel, dayOf, timeOf } from "@/shared/lib";
import { Button, Field, IconButton } from "@/shared/ui";
import { useUserNames } from "@/shared/users";
import { useCanEdit, useEditor } from "../context";
import { useNameVersion, useVersions } from "../versionQueries";
import { Panel } from "./Panel";

export function VersionsPanel({
  shown,
  onShow,
}: {
  /** The version on the screen instead of the canvas as it is now. */
  shown: CanvasVersion | null;
  onShow: (version: CanvasVersion | null) => void;
}) {
  const { editor } = useEditor();
  const canEdit = useCanEdit();
  const { data, isError, hasNextPage, isFetchingNextPage, fetchNextPage } = useVersions();
  const versions = data?.pages.flatMap((it) => it.items) ?? [];
  const close = () => {
    onShow(null);
    editor.setState({ panel: "properties" });
  };
  return (
    <Panel
      title="Versions"
      className="min-h-0 flex-1"
      action={
        <IconButton label="Close" onClick={close}>
          <X size={14} />
        </IconButton>
      }
    >
      {canEdit && !shown && <NameVersion />}
      <div className="flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto px-3 pb-3">
        {isError && <p className="text-sm text-red-700">The versions did not load.</p>}
        {data && versions.length === 0 && (
          <p className="text-sm text-slate-600">There are no versions yet.</p>
        )}
        <ul className="flex flex-col gap-1">
          {versions.map((it) => (
            <li key={it.version}>
              <Row
                version={it}
                isShown={it.version === shown?.version}
                onClick={() => onShow(it.version === shown?.version ? null : it)}
              />
            </li>
          ))}
        </ul>
        {hasNextPage && (
          <Button disabled={isFetchingNextPage} onClick={() => void fetchNextPage()}>
            Show more
          </Button>
        )}
      </div>
    </Panel>
  );
}

/** "Today, 10:30": what a version is called when nobody gave it a name. */
export function useVersionTime(): (version: CanvasVersion) => string {
  const { timezone } = useMe();
  return ({ createdAt }) =>
    `${dayLabel(dayOf(createdAt, timezone), timezone)}, ${timeOf(createdAt, timezone)}`;
}

function Row({
  version,
  isShown,
  onClick,
}: {
  version: CanvasVersion;
  isShown: boolean;
  onClick: () => void;
}) {
  const { timezone } = useMe();
  const time = useVersionTime()(version);
  const names = useUserNames(version.editorIds);
  return (
    <button
      type="button"
      aria-pressed={isShown}
      title={dateTimeOf(version.createdAt, timezone)}
      onClick={onClick}
      className={`w-full rounded px-2 py-1.5 text-left text-sm ${isShown ? "bg-accent-soft" : "hover:bg-slate-100"}`}
    >
      {version.name && <span className="block truncate font-medium">{version.name}</span>}
      <span className={`block ${version.name ? "text-xs text-slate-500" : ""}`}>{time}</span>
      <span className="block truncate text-xs text-slate-500">{names.join(", ")}</span>
    </button>
  );
}

function NameVersion() {
  const naming = useNameVersion();
  const [name, setName] = useState("");
  const other = naming.data?.alreadyNamed;
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!name.trim()) return;
    naming.mutate(
      { name: name.trim(), rename: !!other },
      { onSuccess: ({ alreadyNamed }) => !alreadyNamed && setName("") },
    );
  };
  return (
    <form onSubmit={submit} className="flex flex-col gap-2 px-3 pb-3" noValidate>
      <Field
        label="Name this version"
        autoComplete="off"
        maxLength={80}
        value={name}
        onChange={(event) => {
          setName(event.target.value);
          if (naming.data || naming.error) naming.reset();
        }}
        hint={
          other ? `Nothing changed since “${other}”, so this would replace that name.` : undefined
        }
        error={naming.error ? errorText(naming.error) : undefined}
      />
      <Button type="submit" className="self-end" disabled={!name.trim() || naming.isPending}>
        {other ? "Replace the name" : "Save"}
      </Button>
    </form>
  );
}
