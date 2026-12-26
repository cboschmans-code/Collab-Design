import type { Workspace } from "@collab/api-client";
import { Search } from "lucide-react";
import { lazy, Suspense, useEffect, useState } from "react";

const SearchPalette = lazy(async () => ({
  default: (await import("@/features/search")).SearchPalette,
}));

/** Opens the search with a click or Ctrl+K. */
export function SearchBox({ workspace }: { workspace: Workspace }) {
  const [open, setOpen] = useState(false);
  const [used, setUsed] = useState(false);
  if (open && !used) setUsed(true);
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (!(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) return;
      if (event.key.toLowerCase() !== "k") return;
      event.preventDefault();
      setOpen(true);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="flex min-w-0 flex-1 items-center gap-2 rounded-md border border-slate-300 bg-white px-2 py-1 text-sm text-slate-500 hover:border-slate-400"
      >
        <Search size={14} aria-hidden /> Search
        <kbd className="ml-auto text-xs text-slate-500">Ctrl K</kbd>
      </button>
      {used && (
        <Suspense>
          <SearchPalette workspace={workspace} open={open} onClose={() => setOpen(false)} />
        </Suspense>
      )}
    </>
  );
}
