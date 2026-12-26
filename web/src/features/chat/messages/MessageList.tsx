import type { Workspace } from "@collab/api-client";
import { useVirtualizer } from "@tanstack/react-virtual";
import { ArrowDown } from "lucide-react";
import { useCallback, useEffect, useEffectEvent, useLayoutEffect, useRef, useState } from "react";
import { useMe } from "@/shared/auth";
import { dayLabel } from "@/shared/lib";
import type { Row } from "../model/rows";
import { MessageItem } from "./MessageItem";
import { PendingItem } from "./PendingItem";

const NEAR_END_PX = 80;
const LOAD_MORE_ROWS = 10;

/**
 * A conversation with the newest message at the bottom. Only what is visible is in the page.
 * Stays at the bottom when messages arrive, and stays put when the user has scrolled up.
 */
export function MessageList({
  rows,
  workspace,
  canPost,
  target,
  hasOlder = false,
  hasNewer = false,
  onLoadOlder,
  onLoadNewer,
  onJumpToNewest,
  onOpenThread,
  onSeen,
}: {
  rows: Row[];
  workspace: Workspace;
  canPost: boolean;
  /** The message to open at. Without it, the newest. */
  target?: string | null;
  hasOlder?: boolean;
  hasNewer?: boolean;
  onLoadOlder?: () => void;
  onLoadNewer?: () => void;
  onJumpToNewest?: () => void;
  onOpenThread?: (rootId: string) => void;
  /** The newest message is on the screen. */
  onSeen?: (messageId: string) => void;
}) {
  const me = useMe();
  const scroller = useRef<HTMLDivElement>(null);
  const [atEnd, setAtEnd] = useState(!target);
  const placed = useRef(false);
  const [settled, setSettled] = useState(false);

  // eslint-disable-next-line react-hooks/incompatible-library
  const list = useVirtualizer({
    count: rows.length,
    getScrollElement: () => scroller.current,
    estimateSize: () => 56,
    getItemKey: (index) => rows[index]?.key ?? index,
    overscan: 8,
    paddingStart: 16,
    paddingEnd: 12,
    anchorTo: "end",
    // Opened at an older message: loading what follows must not skip it.
    followOnAppend: !target,
    scrollEndThreshold: NEAR_END_PX,
  });

  // From the page itself: the virtualizer may hear about a scroll after us. Also when the content
  // or the window changes size, because then nobody scrolls.
  const content = useRef<HTMLDivElement>(null);
  const measure = useCallback(() => {
    const it = scroller.current;
    if (it) setAtEnd(it.scrollHeight - it.scrollTop - it.clientHeight <= NEAR_END_PX);
  }, []);
  useEffect(() => {
    let frame = 0;
    const observer = new ResizeObserver(() => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(measure); // after the list has followed what was added
    });
    for (const it of [scroller.current, content.current]) if (it) observer.observe(it);
    return () => {
      cancelAnimationFrame(frame);
      observer.disconnect();
    };
  }, [measure]);

  const items = list.getVirtualItems();
  const first = items[0]?.index;
  const last = items.at(-1)?.index;
  const targetIndex = target
    ? rows.findIndex((it) => it.type === "message" && it.message.id === target)
    : -1;

  // Once, when the first messages are there.
  useLayoutEffect(() => {
    if (placed.current || rows.length === 0) return;
    placed.current = true;
    // Rows that load before it is there would make it aim at another one.
    const onSettled = () => setSettled(true);
    if (targetIndex >= 0) list.scrollToIndex(targetIndex, { align: "center", onSettled });
    else list.scrollToEnd({ onSettled });
  }, [rows.length, targetIndex, list]);

  const loadOlder = useEffectEvent(() => onLoadOlder?.());
  const loadNewer = useEffectEvent(() => onLoadNewer?.());
  const nearStart = first !== undefined && first < LOAD_MORE_ROWS;
  const nearEnd = last !== undefined && last >= rows.length - LOAD_MORE_ROWS;
  useEffect(() => {
    if (settled && nearStart && hasOlder) loadOlder();
  }, [settled, nearStart, hasOlder, rows.length]);
  useEffect(() => {
    if (settled && nearEnd && hasNewer) loadNewer();
  }, [settled, nearEnd, hasNewer, rows.length]);

  // Your own message shows, wherever you were.
  const lastRow = rows.at(-1);
  const ownPending = lastRow?.type === "pending" ? lastRow.key : null;
  useEffect(() => {
    if (ownPending) list.scrollToEnd();
  }, [ownPending, list]);

  const newest = rows.findLast((it) => it.type === "message")?.message;
  const seen = useEffectEvent((id: string) => onSeen?.(id));
  const newestId = newest?.id;
  useEffect(() => {
    if (!newestId || !atEnd || hasNewer) return;
    const report = () => document.hasFocus() && seen(newestId);
    report();
    window.addEventListener("focus", report);
    return () => window.removeEventListener("focus", report);
  }, [newestId, atEnd, hasNewer]);

  // What came in below while the user was reading further up.
  // Pages of history that load below are not new, the last one included.
  const [lastSeen, setLastSeen] = useState({ id: newestId, hasNewer });
  const caughtUp = atEnd || hasNewer || lastSeen.hasNewer;
  if (caughtUp && (lastSeen.id !== newestId || lastSeen.hasNewer !== hasNewer))
    setLastSeen({ id: newestId, hasNewer });
  const missed = !caughtUp && !!lastSeen.id && !!newestId && newestId > lastSeen.id;

  return (
    <div className="relative flex min-h-0 flex-1 flex-col">
      <div
        ref={scroller}
        role="log"
        aria-label="Messages"
        tabIndex={0}
        onScroll={measure}
        className="flex flex-1 flex-col overflow-y-auto [overflow-anchor:none]"
      >
        <div
          ref={content}
          className="relative mt-auto w-full shrink-0"
          style={{ height: list.getTotalSize() }}
        >
          {items.map((item) => {
            const row = rows[item.index];
            return (
              row && (
                <div
                  key={item.key}
                  ref={list.measureElement}
                  data-index={item.index}
                  className="absolute top-0 left-0 w-full hover:z-10"
                  style={{ transform: `translateY(${item.start}px)` }}
                >
                  {row.type === "message" ? (
                    <MessageItem
                      message={row.message}
                      workspace={workspace}
                      continues={row.continues}
                      canPost={canPost}
                      highlighted={row.message.id === target}
                      onOpenThread={onOpenThread}
                    />
                  ) : row.type === "pending" ? (
                    <PendingItem pending={row.pending} continues={row.continues} />
                  ) : (
                    <Separator
                      text={row.type === "day" ? dayLabel(row.day, me.timezone) : "New"}
                      strong={row.type === "unread"}
                    />
                  )}
                </div>
              )
            );
          })}
        </div>
      </div>
      {(!atEnd || hasNewer) && (
        <button
          type="button"
          onClick={() => (hasNewer && onJumpToNewest ? onJumpToNewest() : list.scrollToEnd())}
          className="absolute bottom-3 left-1/2 flex -translate-x-1/2 items-center gap-1 rounded-full bg-accent px-3 py-1 text-sm font-medium text-white shadow-lg hover:bg-accent-strong"
        >
          <ArrowDown size={14} /> {missed ? "New messages" : "Jump to newest"}
        </button>
      )}
    </div>
  );
}

function Separator({ text, strong }: { text: string; strong: boolean }) {
  const colour = strong ? "text-red-700" : "text-slate-500";
  const line = `flex-1 border-t ${strong ? "border-red-300" : "border-slate-200"}`;
  return (
    <div role="separator" className={`flex items-center gap-3 px-4 py-2 text-xs ${colour}`}>
      <span className={line} />
      {text}
      <span className={line} />
    </div>
  );
}
