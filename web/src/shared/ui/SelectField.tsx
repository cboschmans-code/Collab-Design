import { type ComponentProps, useId } from "react";

export function SelectField({
  label,
  hint,
  className = "",
  ...props
}: ComponentProps<"select"> & { label: string; hint?: string }) {
  const id = useId();
  return (
    <div className={`flex flex-col gap-1 ${className}`}>
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      <select
        id={id}
        aria-describedby={hint ? `${id}-note` : undefined}
        className="rounded-md border border-slate-300 bg-white px-3 py-1.5"
        {...props}
      />
      {hint && (
        <p id={`${id}-note`} className="text-xs text-slate-500">
          {hint}
        </p>
      )}
    </div>
  );
}
