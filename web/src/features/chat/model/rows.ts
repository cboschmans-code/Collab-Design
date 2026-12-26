import type { Message } from "@collab/api-client";
import { dayOf } from "@/shared/lib";
import type { OutboxMessage } from "./outbox";

export type Row =
  | { type: "day"; key: string; day: string }
  | { type: "unread"; key: string }
  | { type: "message"; key: string; message: Message; continues: boolean }
  | { type: "pending"; key: string; pending: OutboxMessage; continues: boolean };

const GROUP_MS = 5 * 60_000;

/** The lines of a conversation, oldest first. */
export function buildRows(
  messages: Message[],
  pending: OutboxMessage[],
  options: {
    me: string;
    timezone: string;
    /** Everything after this message was unread when the channel was opened. */
    lastRead?: string | null;
  },
): Row[] {
  const { me, timezone, lastRead } = options;
  const rows: Row[] = [];
  let day = "";
  let author = "";
  let at = 0;
  let marked = !lastRead || (messages[0]?.id ?? "") > lastRead;

  function next(authorId: string, createdAt: string): boolean {
    const time = Date.parse(createdAt);
    const today = dayOf(createdAt, timezone);
    if (today !== day) {
      rows.push({ type: "day", key: `day-${today}`, day: today });
      day = today;
      author = "";
    }
    const continues = author === authorId && time - at < GROUP_MS;
    author = authorId;
    at = time;
    return continues;
  }

  for (const message of messages) {
    if (!marked && lastRead && message.id > lastRead && message.authorId !== me) {
      rows.push({ type: "unread", key: "unread" });
      marked = true;
      author = "";
    }
    const continues = next(message.authorId, message.createdAt);
    // A sent message keeps the key it had while it was pending, so it does not flicker.
    const key = message.authorId === me ? message.clientId : message.id;
    rows.push({ type: "message", key, message, continues: continues && !message.deleted });
  }
  const sent = new Set(messages.filter((it) => it.authorId === me).map((it) => it.clientId));
  for (const it of pending) {
    if (sent.has(it.clientId)) continue;
    // Its time is when it was written; it stands where it will end up, after the others.
    const last = messages.at(-1)?.createdAt ?? "";
    const continues = next(me, it.createdAt > last ? it.createdAt : last);
    rows.push({ type: "pending", key: it.clientId, pending: it, continues });
  }
  return rows;
}
