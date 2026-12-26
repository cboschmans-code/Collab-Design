import { type ComponentProps, useId } from "react";

export function Field({
  label,
  hint,
  error,
  ...props
}: ComponentProps<"input"> & {
  label: string;
  hint?: string | undefined;
  error?: string | undefined;
}) {
  const id = useId();
  const note = error ?? hint;
  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      <input
        id={id}
        aria-invalid={!!error}
        aria-describedby={note ? `${id}-note` : undefined}
        className="rounded-md border border-slate-300 px-3 py-1.5 aria-invalid:border-red-600"
        {...props}
      />
      {note && (
        <p id={`${id}-note`} className={`text-xs ${error ? "text-red-700" : "text-slate-500"}`}>
          {note}
        </p>
      )}
    </div>
  );
}
