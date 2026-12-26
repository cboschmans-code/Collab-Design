import type { ComponentProps } from "react";

const LOOKS = {
  primary: "bg-accent text-white hover:bg-accent-strong",
  plain: "border border-slate-300 bg-white hover:bg-slate-50",
  danger: "bg-red-600 text-white hover:bg-red-700",
};

export function Button({
  look = "plain",
  className = "",
  ...props
}: ComponentProps<"button"> & { look?: keyof typeof LOOKS }) {
  return (
    <button
      type="button"
      className={`rounded-md px-3 py-1.5 text-sm font-medium disabled:opacity-50 ${LOOKS[look]} ${className}`}
      {...props}
    />
  );
}

/** Only an icon to look at, so it needs a label for who cannot see it. */
export function IconButton({
  label,
  className = "",
  ...props
}: ComponentProps<"button"> & { label: string }) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      className={`rounded p-1.5 text-slate-500 hover:bg-slate-200 hover:text-slate-900 disabled:opacity-50 ${className}`}
      {...props}
    />
  );
}
