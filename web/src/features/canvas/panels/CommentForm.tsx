import { useRef, useState } from "react";
import { encodeMentions, MentionField, type MentionValue } from "@/features/chat";
import { errorText } from "@/shared/api";
import { Button } from "@/shared/ui";

const EMPTY: MentionValue = { text: "", mentions: new Map() };
const MAX_LENGTH = 5_000;

/** Writes a comment. What was typed stays there until the server has it. */
export function CommentForm({
  label,
  workspaceId,
  action,
  initial = EMPTY,
  autoFocus = false,
  onSend,
  onCancel,
}: {
  label: string;
  workspaceId: string;
  action: string;
  initial?: MentionValue;
  autoFocus?: boolean;
  onSend: (body: string) => Promise<unknown>;
  onCancel?: () => void;
}) {
  const field = useRef<HTMLTextAreaElement>(null);
  const [value, setValue] = useState(initial);
  const [isSending, setSending] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const isEmpty = !value.text.trim();

  async function send() {
    if (isEmpty || isSending) return;
    setSending(true);
    setError(null);
    try {
      await onSend(encodeMentions(value.text, value.mentions).trim());
      setValue(EMPTY);
    } catch (it) {
      setError(it);
    } finally {
      setSending(false);
    }
  }

  return (
    <div className="rounded-lg border border-slate-300 bg-white text-sm focus-within:border-accent">
      <MentionField
        ref={field}
        value={value}
        onChange={setValue}
        onSubmit={() => void send()}
        {...(onCancel && { onCancel })}
        label={label}
        placeholder={label}
        workspaceId={workspaceId}
        maxLength={MAX_LENGTH}
        autoFocus={autoFocus}
        listBelow
      />
      {error !== null && (
        <p role="alert" className="px-3 text-xs text-red-700">
          {errorText(error)}
        </p>
      )}
      <div className="flex justify-end gap-2 p-1.5">
        {onCancel && <Button onClick={onCancel}>Cancel</Button>}
        <Button look="primary" disabled={isEmpty || isSending} onClick={() => void send()}>
          {action}
        </Button>
      </div>
    </div>
  );
}
