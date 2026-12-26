import { useToasts } from "./toasts";

export function Toaster() {
  const toasts = useToasts((it) => it.toasts);
  return (
    <div
      role="status"
      className="pointer-events-none fixed inset-x-0 top-4 z-60 flex flex-col items-center gap-2 px-4"
    >
      {toasts.map((it) => (
        <p key={it.id} className="rounded-md bg-slate-900 px-4 py-2 text-sm text-white shadow-lg">
          {it.text}
        </p>
      ))}
    </div>
  );
}
