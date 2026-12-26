import { useMe } from "@/shared/auth";
import { Attachments } from "@/features/assets";
import { errorText } from "@/shared/api";
import { useOnline } from "@/shared/realtime";
import { UserAvatar } from "@/shared/users";
import { useOutbox } from "../context";
import type { OutboxMessage } from "../model/outbox";
import { MessageText } from "./MessageText";

export function PendingItem({
  pending,
  continues,
}: {
  pending: OutboxMessage;
  continues: boolean;
}) {
  const me = useMe();
  const outbox = useOutbox();
  const online = useOnline();
  const failed = pending.state === "failed";
  return (
    <article
      aria-label={failed ? "Message not sent" : "Sending a message"}
      className={`flex gap-3 px-4 ${continues ? "py-0.5" : "pt-2 pb-0.5"}`}
    >
      <div className="w-9 shrink-0">{!continues && <UserAvatar id={me.id} />}</div>
      <div className="min-w-0 flex-1">
        {!continues && <p className="font-semibold">{me.displayName}</p>}
        <div className={failed ? "" : "opacity-60"}>
          {pending.text && <MessageText text={pending.text} />}
          <Attachments assetIds={pending.assetIds ?? []} />
        </div>
        {!online && !failed && (
          <p className="text-xs text-slate-500">Goes out when you are connected again</p>
        )}
        {failed && (
          <p role="alert" className="flex gap-3 text-sm text-red-700">
            Not sent. {errorText(pending.error)}
            <button
              type="button"
              className="font-medium underline"
              onClick={() => outbox.retry(pending.clientId)}
            >
              Retry
            </button>
            <button
              type="button"
              className="font-medium underline"
              onClick={() => outbox.remove(pending.clientId)}
            >
              Delete
            </button>
          </p>
        )}
      </div>
    </article>
  );
}
