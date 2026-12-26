import { useUserNames } from "@/shared/users";
import { useChatStore } from "../model/store";

export function TypingLine({ channelId }: { channelId: string }) {
  const typing = useChatStore((it) => it.typing[channelId]);
  const names = useUserNames(Object.keys(typing ?? {}));
  const text =
    names.length === 0
      ? ""
      : names.length === 1
        ? `${names[0]} is typing…`
        : names.length === 2
          ? `${names[0]} and ${names[1]} are typing…`
          : "Several people are typing…";
  return (
    <p aria-live="polite" className="h-5 px-5 text-xs text-slate-500">
      {text}
    </p>
  );
}
