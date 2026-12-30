import type { Message } from "@collab/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { type ReactNode, useEffect, useState } from "react";
import { useMe } from "@/shared/auth";
import { useSocket } from "@/shared/realtime";
import { ChatContext } from "./context";
import { addMessage } from "./model/cache";
import { chatKeys } from "./model/keys";
import { Outbox, type OutboxMessage, outboxStorage } from "./model/outbox";
import { fetchAgain, liveUpdates } from "./model/realtime";
import { useChatStore } from "./model/store";
import { reportPresence } from "./queries";

const HEARTBEAT_MS = 25_000;

/** Keeps chat going while someone is signed in, whatever screen is open. */
export function ChatProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const socket = useSocket();
  const me = useMe().id;
  const [outbox] = useState(
    () =>
      new Outbox(socket, outboxStorage(me), (message, id, createdAt) =>
        addMessage(queryClient, sentMessage(message, id, createdAt, me)),
      ),
  );

  useEffect(() => {
    const stop = [
      socket.on(
        "event",
        liveUpdates({
          queryClient,
          me,
          isViewing: (id) => document.hasFocus() && useChatStore.getState().viewing === id,
          onOwnMessage: (clientId) => outbox.arrived(clientId),
        }),
      ),
      socket.on("reconnected", () => fetchAgain(queryClient)),
      socket.on("refused", () => {
        void queryClient.invalidateQueries({ queryKey: chatKeys.channelLists });
      }),
    ];
    void outbox.start();
    return () => {
      for (const it of stop) it();
      outbox.stop();
    };
  }, [socket, queryClient, outbox, me]);

  useEffect(() => {
    const beat = () => reportPresence(socket);
    const timer = setInterval(beat, HEARTBEAT_MS);
    const stop = socket.status.subscribe(({ online }) => online && beat());
    window.addEventListener("focus", beat);
    window.addEventListener("blur", beat);
    beat();
    return () => {
      clearInterval(timer);
      stop();
      window.removeEventListener("focus", beat);
      window.removeEventListener("blur", beat);
    };
  }, [socket]);

  return <ChatContext value={outbox}>{children}</ChatContext>;
}

/** What the server saved, as far as we know it. The live event has the rest. */
function sentMessage(sent: OutboxMessage, id: string, createdAt: string, me: string): Message {
  return {
    id,
    channelId: sent.channelId,
    threadRootId: sent.threadRootId ?? null,
    authorId: me,
    clientId: sent.clientId,
    text: sent.text,
    mentions: [],
    mentionsEveryone: false,
    assetIds: sent.assetIds ?? [],
    replyCount: 0,
    participantIds: [],
    reactions: [],
    deleted: false,
    createdAt,
  };
}
