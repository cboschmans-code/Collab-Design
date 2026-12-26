import { createContext, use } from "react";
import type { Outbox } from "./model/outbox";

export const ChatContext = createContext<Outbox | null>(null);

export function useOutbox(): Outbox {
  const outbox = use(ChatContext);
  if (!outbox) throw new Error("useOutbox needs a ChatProvider above it");
  return outbox;
}
