import type { User } from "@collab/api-client";
import {
  type KeyboardEvent,
  type RefObject,
  useId,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import { useMembers } from "@/features/workspaces";
import { UserAvatar } from "@/shared/users";
import { mentionLabel, type Mentions, mentionQuery } from "../model/mentions";

export interface MentionValue {
  text: string;
  mentions: Mentions;
}

const MAX_HEIGHT = 240;

/** A text field that grows with its text and offers people after an @. */
export function MentionField({
  ref,
  value,
  onChange,
  onSubmit,
  onCancel,
  label,
  placeholder,
  workspaceId,
  autoFocus = false,
  maxLength = 40_000,
  listBelow = false,
}: {
  ref: RefObject<HTMLTextAreaElement | null>;
  value: MentionValue;
  onChange: (value: MentionValue) => void;
  onSubmit: () => void;
  onCancel?: () => void;
  label: string;
  placeholder?: string;
  workspaceId: string;
  autoFocus?: boolean;
  maxLength?: number;
  /** For a field with little room above it. */
  listBelow?: boolean;
}) {
  const [cursor, setCursor] = useState(value.text.length);
  const [active, setActive] = useState(0);
  /** Where the @ stands that needs no more help: someone was chosen, or the list was closed. */
  const [dismissed, setDismissed] = useState<number | null>(null);
  const listId = useId();
  const moveCursor = useRef<number | null>(null);

  const typed = mentionQuery(value.text, cursor);
  const asking = typed !== null && typed.start !== dismissed;
  const { data: members } = useMembers(workspaceId, typed?.query.trim() ?? "", asking);
  // While the next answer is on its way, `members` is still for a shorter name.
  const wanted = typed?.query.trim().toLowerCase() ?? "";
  const people = (asking ? (members ?? []) : [])
    .map((it) => it.user)
    .filter((it) => `${it.displayName} ${it.email}`.toLowerCase().includes(wanted))
    .slice(0, 8);
  const chosen = people[Math.min(active, people.length - 1)];

  useLayoutEffect(() => {
    const field = ref.current;
    if (!field) return;
    field.style.height = "auto";
    field.style.height = `${Math.min(field.scrollHeight, MAX_HEIGHT)}px`;
  }, [ref, value.text]);

  // Together with the new text, or the next key could land in the wrong place.
  useLayoutEffect(() => {
    if (moveCursor.current === null) return;
    ref.current?.focus();
    ref.current?.setSelectionRange(moveCursor.current, moveCursor.current);
    moveCursor.current = null;
  }, [ref, value.text]);

  function insert(user: User) {
    if (!typed) return;
    const name = mentionLabel(user, value.mentions);
    const before = `${value.text.slice(0, typed.start)}@${name} `;
    onChange({
      text: before + value.text.slice(cursor),
      mentions: new Map(value.mentions).set(name, user.id),
    });
    setCursor(before.length);
    setDismissed(typed.start);
    setActive(0);
    moveCursor.current = before.length;
  }

  function onKeyDown(event: KeyboardEvent) {
    // While composing a character, Enter belongs to the input method.
    if (event.nativeEvent.isComposing) return;
    if (chosen) {
      if (event.key === "ArrowDown" || event.key === "ArrowUp") {
        event.preventDefault();
        const step = event.key === "ArrowDown" ? 1 : -1;
        setActive((active + step + people.length) % people.length);
        return;
      }
      if (event.key === "Enter" || event.key === "Tab") {
        event.preventDefault();
        insert(chosen);
        return;
      }
      if (event.key === "Escape") {
        event.preventDefault();
        event.stopPropagation();
        setDismissed(typed?.start ?? null);
        return;
      }
    }
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      onSubmit();
    }
    if (event.key === "Escape") onCancel?.();
  }

  return (
    <div className="relative flex-1">
      {chosen && (
        <ul
          id={listId}
          role="listbox"
          aria-label="People"
          className={`absolute left-0 z-20 w-72 ${listBelow ? "top-full mt-1" : "bottom-full mb-1"} rounded-md border border-slate-200 bg-white p-1 shadow-lg`}
        >
          {people.map((it) => (
            <li
              key={it.id}
              id={`${listId}-${it.id}`}
              role="option"
              aria-selected={it === chosen}
              // Before the field loses focus.
              onMouseDown={(event) => {
                event.preventDefault();
                insert(it);
              }}
              className="flex cursor-pointer items-center gap-2 rounded px-2 py-1 text-sm hover:bg-slate-100 aria-selected:bg-slate-100"
            >
              <UserAvatar id={it.id} size={20} />
              <span className="truncate">{it.displayName}</span>
            </li>
          ))}
        </ul>
      )}
      <textarea
        ref={ref}
        rows={1}
        autoFocus={autoFocus}
        aria-label={label}
        aria-autocomplete="list"
        aria-controls={chosen ? listId : undefined}
        aria-activedescendant={chosen && `${listId}-${chosen.id}`}
        placeholder={placeholder}
        value={value.text}
        maxLength={maxLength}
        onChange={(event) => {
          const { value: text, selectionStart } = event.target;
          setCursor(selectionStart);
          setActive(0);
          if (!mentionQuery(text, selectionStart)?.query) setDismissed(null);
          onChange({ ...value, text });
        }}
        onSelect={(event) => setCursor(event.currentTarget.selectionStart)}
        onKeyDown={onKeyDown}
        className="block w-full resize-none bg-transparent px-3 py-2 outline-none"
      />
    </div>
  );
}
