import type { SignedInUser } from "@collab/api-client";
import { createContext, use } from "react";
import { useStore } from "zustand";
import type { AuthSession } from "./AuthSession";

export const SessionContext = createContext<AuthSession | null>(null);

export function useSession(): AuthSession {
  const session = use(SessionContext);
  if (!session) throw new Error("useSession needs a SessionContext above it");
  return session;
}

/** The signed-in user. Only below the point where the app has a session. */
export function useMe(): SignedInUser {
  const user = useStore(useSession().store, (it) => it.session?.user);
  if (!user) throw new Error("Nobody is signed in");
  return user;
}
