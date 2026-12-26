import { createContext, use } from "react";
import { useStore } from "zustand";
import type { ChatSocket } from "./ChatSocket";

export const SocketContext = createContext<ChatSocket | null>(null);

export function useSocket(): ChatSocket {
  const socket = use(SocketContext);
  if (!socket) throw new Error("useSocket needs a SocketContext above it");
  return socket;
}

export function useOnline(): boolean {
  return useStore(useSocket().status, (it) => it.online);
}
