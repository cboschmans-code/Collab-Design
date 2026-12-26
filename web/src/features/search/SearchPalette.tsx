import type { SearchHit, Workspace } from "@collab/api-client";
import { Search } from "lucide-react";
import { Dialog } from "radix-ui";
import { type KeyboardEvent, type ReactNode, useEffect, useId, useState } from "react";
import { useNavigate } from "react-router";
import { ChannelIcon, useNamedChannels } from "@/features/chat";
import { HitText } from "./HitText";
import { MAX_QUERY, useSearch } from "./queries";
import { useOpenHit } from "./useOpenHit";

const WAIT_MS = 250;
const MAX_CHANNELS = 5;
const MAX_HITS = 8;

interface Entry {
  key: string;
  content: ReactNode;
  run: () => void;
}

/** Channels at once, and results of the server when the user stops typing. */
export function SearchPalette({
  workspace,
  open,
  onClose,
}: {
  workspace: Workspace;
  open: boolean;
  onClose: () => void;
}) {
  // Stays when the palette closes: a file opens on top of the page.
  const hits = useOpenHit(workspace.slug);
  return (
    <>
      {open && <Palette workspace={workspace} onOpenHit={hits.open} onClose={onClose} />}
      {hits.preview}
    </>
  );
}

function Palette({
  workspace,
  onOpenHit,
  onClose,
}: {
  workspace: Workspace;
  onOpenHit: (hit: SearchHit) => void;
  onClose: () => void;
}) {
  const navigate = useNavigate();
  const listId = useId();
  const [text, setText] = useState("");
  const [active, setActive] = useState(0);
  const wanted = text.trim();
  const asked = useLater(wanted, WAIT_MS);
  const search = useSearch(workspace.id, asked, {}, MAX_HITS);
  const channels = useNamedChannels(workspace.id)
    .filter(({ channel, name }) =>
      wanted ? name.toLowerCase().includes(wanted.toLowerCase()) : !channel.archived,
    )
    .slice(0, MAX_CHANNELS);
  const hits = wanted && asked ? (search.data?.pages[0]?.items ?? []) : [];

  const entries: Entry[] = [
    ...channels.map(({ channel, name }) => ({
      key: channel.id,
      content: (
        <>
          {channel.kind === "CHANNEL" && <ChannelIcon channel={channel} />}
          <span className="truncate font-medium">{name}</span>
        </>
      ),
      run: () => void navigate(`/w/${workspace.slug}/c/${channel.id}`),
    })),
    ...hits.map((hit) => ({
      key: hit.id,
      content: <HitText hit={hit} />,
      run: () => onOpenHit(hit),
    })),
    ...(wanted
      ? [
          {
            key: "all",
            content: (
              <>
                <Search size={16} aria-hidden /> All results for “{wanted}”
              </>
            ),
            run: () => void navigate(`/w/${workspace.slug}/search?q=${encodeURIComponent(wanted)}`),
          },
        ]
      : []),
  ];
  const chosen = entries[Math.min(active, entries.length - 1)];

  function run(entry: Entry) {
    onClose();
    entry.run();
  }

  function onKeyDown(event: KeyboardEvent) {
    if (event.nativeEvent.isComposing || !chosen) return;
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      const step = event.key === "ArrowDown" ? 1 : -1;
      setActive((entries.indexOf(chosen) + step + entries.length) % entries.length);
    } else if (event.key === "Enter") {
      event.preventDefault();
      run(chosen);
    }
  }

  return (
    <Dialog.Root open onOpenChange={(open) => !open && onClose()}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-slate-900/40" />
        <Dialog.Content
          aria-describedby={undefined}
          className="fixed top-[10dvh] left-1/2 z-50 flex max-h-[75dvh] w-[min(38rem,calc(100vw-2rem))] -translate-x-1/2 flex-col overflow-hidden rounded-lg bg-white shadow-xl"
        >
          <Dialog.Title className="sr-only">Search</Dialog.Title>
          <input
            autoFocus
            role="combobox"
            aria-label="Search"
            aria-expanded={entries.length > 0}
            aria-controls={listId}
            aria-activedescendant={chosen && `${listId}-${chosen.key}`}
            placeholder={`Search in ${workspace.name}`}
            maxLength={MAX_QUERY}
            value={text}
            onChange={(event) => {
              setText(event.target.value);
              setActive(0);
            }}
            onKeyDown={onKeyDown}
            className="border-b border-slate-200 px-4 py-3 outline-none"
          />
          <ul id={listId} role="listbox" aria-label="Results" className="overflow-y-auto p-1">
            {entries.map((it) => (
              <li
                key={it.key}
                id={`${listId}-${it.key}`}
                role="option"
                aria-selected={it === chosen}
                onClick={() => run(it)}
                className="flex cursor-pointer items-center gap-2 rounded px-3 py-2 text-sm hover:bg-slate-50 aria-selected:bg-slate-100"
              >
                {it.content}
              </li>
            ))}
          </ul>
          {wanted && search.isError && (
            <p className="px-4 pb-3 text-sm text-red-700">The search did not work. Try again.</p>
          )}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

/** A value once it has stayed the same for a while. */
function useLater(value: string, ms: number): string {
  const [later, setLater] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setLater(value), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return later;
}
