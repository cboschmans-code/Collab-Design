import type { SearchKind, User, Workspace } from "@collab/api-client";
import { type FormEvent, useState } from "react";
import { useSearchParams } from "react-router";
import { useNamedChannels } from "@/features/chat";
import { PeoplePicker, useCurrentWorkspace } from "@/features/workspaces";
import { errorText } from "@/shared/api";
import { Button, Modal } from "@/shared/ui";
import { useUserName } from "@/shared/users";
import { HitText } from "./HitText";
import { MAX_QUERY, useSearch } from "./queries";
import { useOpenHit } from "./useOpenHit";

const PAGE = 30;
const TABS: { kind: SearchKind | null; label: string }[] = [
  { kind: null, label: "All" },
  { kind: "MESSAGE", label: "Messages" },
  { kind: "DOCUMENT", label: "Canvases" },
  { kind: "FILE", label: "Files" },
];

export function SearchScreen() {
  const workspace = useCurrentWorkspace();
  return workspace ? <Results key={workspace.id} workspace={workspace} /> : null;
}

/** The address has the question, so that it can be shared and the back button works. */
function Results({ workspace }: { workspace: Workspace }) {
  const [params, setParams] = useSearchParams();
  const q = (params.get("q") ?? "").trim().slice(0, MAX_QUERY);
  const kind = TABS.find((it) => it.kind === params.get("kind"))?.kind ?? null;
  const channel = params.get("in") ?? "";
  const author = params.get("from") ?? "";
  const after = params.get("after") ?? "";
  const until = params.get("until") ?? "";
  const search = useSearch(
    workspace.id,
    q,
    {
      ...(kind && { kind }),
      ...(channel && { containerId: channel }),
      ...(author && { authorId: author }),
      ...startOf(after, 0, "after"),
      ...startOf(until, 1, "before"),
    },
    PAGE,
  );
  const hits = useOpenHit(workspace.slug);
  const items = search.data?.pages.flatMap((it) => it.items) ?? [];

  function set(name: string, value: string) {
    setParams((current) => {
      const next = new URLSearchParams(current);
      if (value) next.set(name, value);
      else next.delete(name);
      return next;
    });
  }

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <header className="flex flex-col gap-3 border-b border-slate-200 px-4 pt-3">
        <h1 className="sr-only">Search</h1>
        <QueryForm key={q} initial={q} onSearch={(value) => set("q", value)} />
        <div className="flex flex-wrap items-center gap-2 text-sm">
          <ChannelFilter
            workspaceId={workspace.id}
            value={channel}
            onChange={(it) => set("in", it)}
          />
          <AuthorFilter
            workspaceId={workspace.id}
            value={author}
            onChange={(it) => set("from", it)}
          />
          <DateFilter label="From date" value={after} onChange={(it) => set("after", it)} />
          <DateFilter label="Until date" value={until} onChange={(it) => set("until", it)} />
        </div>
        <div role="group" aria-label="Kind of result" className="flex gap-4 text-sm">
          {TABS.map((it) => (
            <button
              key={it.label}
              type="button"
              aria-pressed={it.kind === kind}
              onClick={() => set("kind", it.kind ?? "")}
              className="border-b-2 border-transparent pb-2 text-slate-600 aria-pressed:border-accent aria-pressed:font-medium aria-pressed:text-slate-900"
            >
              {it.label}
            </button>
          ))}
        </div>
      </header>
      <div className="flex-1 overflow-y-auto" aria-busy={search.isFetching}>
        {!q && <p className="p-6 text-slate-600">Type what you are looking for.</p>}
        {q && search.isError && <p className="p-6 text-red-700">{errorText(search.error)}</p>}
        {q && search.isSuccess && !search.isPlaceholderData && items.length === 0 && (
          <p className="p-6 text-slate-600">Nothing found. Try fewer words or filters.</p>
        )}
        {q && (
          <ul aria-label="Results">
            {items.map((hit) => (
              <li key={hit.id} className="border-b border-slate-100">
                <button
                  type="button"
                  onClick={() => hits.open(hit)}
                  className="flex w-full px-4 py-3 text-left text-sm hover:bg-slate-50"
                >
                  <HitText hit={hit} />
                </button>
              </li>
            ))}
          </ul>
        )}
        {q && search.hasNextPage && (
          <div className="flex justify-center p-4">
            <Button
              disabled={search.isFetchingNextPage}
              onClick={() => void search.fetchNextPage()}
            >
              Show more
            </Button>
          </div>
        )}
      </div>
      {hits.preview}
    </div>
  );
}

/** Midnight at the start of a day here, or of the day after it. */
function startOf(day: string, plus: 0 | 1, name: "after" | "before") {
  const [year = 0, month = 0, date = 0] = day.split("-").map(Number);
  const at = new Date(year, month - 1, date + plus);
  return day && !Number.isNaN(at.getTime()) ? { [name]: at.toISOString() } : {};
}

function QueryForm({ initial, onSearch }: { initial: string; onSearch: (text: string) => void }) {
  const [text, setText] = useState(initial);
  return (
    <form
      role="search"
      className="flex gap-2"
      onSubmit={(event: FormEvent) => {
        event.preventDefault();
        onSearch(text.trim());
      }}
    >
      <input
        type="search"
        aria-label="Search"
        autoFocus={!initial}
        maxLength={MAX_QUERY}
        value={text}
        onChange={(event) => setText(event.target.value)}
        className="min-w-0 flex-1 rounded-md border border-slate-300 px-3 py-1.5"
      />
      <Button type="submit" look="primary">
        Search
      </Button>
    </form>
  );
}

const FILTER = "rounded-md border border-slate-300 bg-white px-2 py-1";

function ChannelFilter({
  workspaceId,
  value,
  onChange,
}: {
  workspaceId: string;
  value: string;
  onChange: (channelId: string) => void;
}) {
  const channels = useNamedChannels(workspaceId);
  return (
    <select
      aria-label="Channel"
      value={value}
      onChange={(event) => onChange(event.target.value)}
      className={`max-w-48 ${FILTER}`}
    >
      <option value="">Any channel</option>
      {channels.map(({ channel, name }) => (
        <option key={channel.id} value={channel.id}>
          {channel.kind === "DM" ? name : `#${name}`}
        </option>
      ))}
    </select>
  );
}

function AuthorFilter({
  workspaceId,
  value,
  onChange,
}: {
  workspaceId: string;
  value: string;
  onChange: (userId: string) => void;
}) {
  const [choosing, setChoosing] = useState(false);
  function choose(users: User[]) {
    onChange(users[0]?.id ?? "");
    setChoosing(false);
  }
  return (
    <>
      <button
        type="button"
        className={FILTER}
        onClick={() => (value ? onChange("") : setChoosing(true))}
      >
        {value ? <ChosenAuthor id={value} /> : "From anyone"}
      </button>
      {choosing && (
        <Modal title="Written by" onClose={() => setChoosing(false)}>
          <PeoplePicker
            workspaceId={workspaceId}
            chosen={[]}
            onChange={choose}
            exclude={[]}
            max={1}
          />
        </Modal>
      )}
    </>
  );
}

function ChosenAuthor({ id }: { id: string }) {
  return <>From {useUserName(id)} ✕</>;
}

function DateFilter({
  label,
  value,
  onChange,
}: {
  label: string;
  value: string;
  onChange: (day: string) => void;
}) {
  return (
    <label className="flex items-center gap-1.5 text-slate-600">
      {label}
      <input
        type="date"
        value={value}
        onChange={(event) => onChange(event.target.value)}
        className={FILTER}
      />
    </label>
  );
}
