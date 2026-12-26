import type { beforeHandleAwarenessPayload, Extension } from "@hocuspocus/server";
import { type Context, sessionOf } from "./rooms.js";

const isObject = (value: unknown): value is Record<string, unknown> =>
  typeof value === "object" && value !== null && !Array.isArray(value);

/**
 * Makes sure that a cursor carries the name of whoever moves it. Clients also send back what they
 * received about others, so a state of someone else is left out instead of renamed.
 */
export class PresenceExtension implements Extension<Context> {
  readonly extensionName = "presence";

  beforeHandleAwareness(it: beforeHandleAwarenessPayload<Context>): Promise<void> {
    const { connection, states, removedClients, awareness } = it;
    if (!connection) return Promise.resolve();
    const { userId, name } = sessionOf(connection);
    const isOfSomeoneElse = (client: number) => {
      const known: unknown = awareness.getStates().get(client)?.["user"];
      return isObject(known) && known["id"] !== userId;
    };
    for (const [client, state] of [...states]) {
      if (!isObject(state) || isOfSomeoneElse(client)) states.delete(client);
      else state["user"] = { ...(isObject(state["user"]) ? state["user"] : {}), id: userId, name };
    }
    for (const client of [...removedClients]) {
      if (isOfSomeoneElse(client)) removedClients.delete(client);
    }
    return Promise.resolve();
  }
}
