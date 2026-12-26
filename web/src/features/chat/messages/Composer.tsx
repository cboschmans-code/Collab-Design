import type { Channel } from "@collab/api-client";
import { SendHorizontal, Smile } from "lucide-react";
import { useRef, useState } from "react";
import { uuid7 } from "@/shared/lib";
import { useSocket } from "@/shared/realtime";
import { IconButton } from "@/shared/ui";
import { useOutbox } from "../context";
import { encodeMentions, type Mentions } from "../model/mentions";
import { setDraft, useChatStore } from "../model/store";
import { EmojiPicker } from "./EmojiPicker";
import { MentionField } from "./MentionField";

const TYPING_MS = 3_000;
const NOBODY: Mentions = new Map();

/** Give it the channel or thread as `key`: the draft belongs to that. */
export function Composer({
  channel,
  threadRootId,
  placeholder,
  onSend,
}: {
  channel: Channel;
  threadRootId?: string;
  placeholder: string;
  onSend?: () => void;
}) {
  const outbox = useOutbox();
  const socket = useSocket();
  const place = threadRootId ?? channel.id;
  const text = useChatStore((it) => it.drafts[place] ?? "");
  const [mentions, setMentions] = useState(NOBODY);
  const field = useRef<HTMLTextAreaElement>(null);
  const lastTyping = useRef(0);

  function change(value: { text: string; mentions: Mentions }) {
    setDraft(place, value.text);
    setMentions(value.mentions);
    if (value.text && Date.now() - lastTyping.current > TYPING_MS) {
      lastTyping.current = Date.now();
      socket.send(`/app/channels/${channel.id}/typing`, {});
    }
  }

  function send() {
    if (!text.trim()) return;
    outbox.add({
      clientId: uuid7(),
      channelId: channel.id,
      text: encodeMentions(text, mentions),
      ...(threadRootId && { threadRootId }),
    });
    setDraft(place, "");
    setMentions(NOBODY);
    lastTyping.current = 0;
    onSend?.();
  }

  function insert(emoji: string) {
    const at = field.current?.selectionStart ?? text.length;
    setDraft(place, text.slice(0, at) + emoji + text.slice(at));
    field.current?.focus();
  }

  return (
    <form
      className="mx-4 mb-4 flex items-end rounded-lg border border-slate-300 focus-within:border-accent"
      onSubmit={(event) => {
        event.preventDefault();
        send();
      }}
    >
      <MentionField
        ref={field}
        value={{ text, mentions }}
        onChange={change}
        onSubmit={send}
        label={placeholder}
        placeholder={placeholder}
        workspaceId={channel.workspaceId}
        autoFocus
      />
      <EmojiPicker
        onPick={insert}
        trigger={
          <IconButton label="Emoji" className="mb-1">
            <Smile size={18} />
          </IconButton>
        }
      />
      <IconButton label="Send" type="submit" className="mr-1 mb-1" disabled={!text.trim()}>
        <SendHorizontal size={18} />
      </IconButton>
    </form>
  );
}
