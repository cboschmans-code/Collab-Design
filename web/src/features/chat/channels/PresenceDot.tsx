import { useChatStore } from "../model/store";

const LOOKS = {
  online: { label: "online", className: "bg-emerald-500" },
  away: { label: "away", className: "bg-amber-400" },
  offline: { label: "offline", className: "border border-slate-400" },
};

export function PresenceDot({ userId }: { userId: string }) {
  const status = useChatStore((it) => it.presence[userId] ?? "offline");
  const { label, className } = LOOKS[status];
  return (
    <span
      role="img"
      aria-label={label}
      className={`inline-block size-2.5 shrink-0 rounded-full ${className}`}
    />
  );
}
