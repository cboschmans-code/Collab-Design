import { Popover } from "radix-ui";
import { type ReactNode, useState } from "react";

const EMOJI = Array.from(
  "👍👎🎉😂😄😍🤔😮😢😡👀🙏👏💪🔥✅❌⭐🚀💯🐛💡📌⏰☕🍕🎂🌴🤝🙌👋🤷😅😎🥳🤯😴🤖💚💙",
);

/** The emoji that people use most. */
export function EmojiPicker({
  trigger,
  onPick,
}: {
  trigger: ReactNode;
  onPick: (emoji: string) => void;
}) {
  const [open, setOpen] = useState(false);
  return (
    <Popover.Root open={open} onOpenChange={setOpen}>
      <Popover.Trigger asChild>{trigger}</Popover.Trigger>
      <Popover.Portal>
        <Popover.Content
          aria-label="Choose an emoji"
          sideOffset={4}
          collisionPadding={8}
          className="z-30 grid grid-cols-8 gap-0.5 rounded-md border border-slate-200 bg-white p-2 shadow-lg"
        >
          {EMOJI.map((it) => (
            <button
              key={it}
              type="button"
              className="rounded p-1 text-xl hover:bg-slate-100"
              onClick={() => {
                setOpen(false);
                onPick(it);
              }}
            >
              {it}
            </button>
          ))}
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  );
}
