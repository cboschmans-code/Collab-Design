import { type ReactNode, useEffect, useRef, useState } from "react";

export function Panel({
  title,
  action,
  className = "",
  children,
}: {
  title: string;
  action?: ReactNode;
  className?: string;
  children: ReactNode;
}) {
  return (
    <section aria-label={title} className={`flex flex-col ${className}`}>
      <div className="flex h-9 shrink-0 items-center justify-between px-3">
        <h2 className="text-xs font-semibold text-slate-600">{title}</h2>
        {action}
      </div>
      {children}
    </section>
  );
}

/** A name that becomes a field on a double click. */
export function EditableName({
  name,
  label,
  canEdit,
  maxLength = 120,
  onRename,
  className = "",
}: {
  name: string;
  label: string;
  canEdit: boolean;
  maxLength?: number;
  onRename: (name: string) => void;
  className?: string;
}) {
  const [isEditing, setEditing] = useState(false);
  const field = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (isEditing) field.current?.select();
  }, [isEditing]);
  if (!isEditing) {
    return (
      <span
        className={`truncate ${className}`}
        onDoubleClick={() => canEdit && setEditing(true)}
        title={canEdit ? `${name} (double-click to rename)` : name}
      >
        {name}
      </span>
    );
  }
  const finish = (value: string) => {
    setEditing(false);
    if (value.trim() && value.trim() !== name) onRename(value.trim());
  };
  return (
    <input
      ref={field}
      aria-label={label}
      defaultValue={name}
      maxLength={maxLength}
      className={`min-w-0 flex-1 rounded border border-accent bg-white px-1 text-slate-900 ${className}`}
      onClick={(event) => event.stopPropagation()}
      onBlur={(event) => finish(event.target.value)}
      onKeyDown={(event) => {
        if (event.key === "Enter") finish(event.currentTarget.value);
        if (event.key === "Escape") setEditing(false);
      }}
    />
  );
}
