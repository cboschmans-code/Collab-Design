import {
  type Connection,
  type Document,
  type Hocuspocus,
  OutgoingMessage,
} from "@hocuspocus/server";
import type { WebSocket } from "ws";
import { Frame, type RedisRelay } from "../adapters/redisRelay.js";
import type { CloseCode } from "../domain/closeCodes.js";
import type { ServerMessage } from "../domain/messages.js";
import type { Session } from "../domain/session.js";

/** Between authentication and the moment that Hocuspocus knows the connection. */
export interface Opening {
  documentId: string;
  /** Something changed in the meantime, so what Canvas said may be out of date. */
  stale: boolean;
}

/** What Hocuspocus keeps for us with every connection. The rest comes with authentication. */
export interface Context {
  socket: WebSocket;
  opening: Opening;
  session: Session;
}

/**
 * Marks changes that come from the log, a snapshot or another pod. Hocuspocus schedules no snapshot
 * for this origin, and sends the change to the clients of this pod.
 */
export const FROM_ELSEWHERE = { source: "redis" } as const;

export const contextOf = (connection: Connection) => connection.context as Context;
export const sessionOf = (connection: Connection) => contextOf(connection).session;

/**
 * Asks for everything that we do not have, such as edits from before someone was allowed to edit.
 * Later edits build on those, so without them nothing of this client can be applied.
 */
export function askForMissing(connection: Connection): void {
  const message = new OutgoingMessage(connection.messageAddress)
    .createSyncMessage()
    .writeFirstSyncStepFor(connection.document);
  connection.send(message.toUint8Array());
}

export function tell(connection: Connection, message: ServerMessage): void {
  connection.sendStateless(JSON.stringify(message));
}

/**
 * The socket itself has to close for the client to see our code, and it goes first: otherwise
 * Hocuspocus says that the document is closed, which the client takes for a close with code 1000.
 * The second line takes them out of the document at once, however long the client takes to answer.
 */
export function end(connection: Connection, code: CloseCode, reason: string = String(code)): void {
  connection.webSocket.close(code, reason);
  connection.close({ code, reason });
}

/** The documents that are open on this pod. */
export class Rooms {
  constructor(
    private readonly hocuspocus: Hocuspocus<Context>,
    private readonly relay: RedisRelay,
  ) {}

  all(): Document[] {
    return [...this.hocuspocus.documents.values()];
  }

  get(documentId: string): Document | undefined {
    return this.hocuspocus.documents.get(documentId);
  }

  /** Tells everyone who has the document open, on every pod. */
  announce(document: Document, message: ServerMessage): void {
    const payload = JSON.stringify(message);
    document.broadcastStateless(payload);
    this.relay.publish(document.name, Frame.Stateless, payload);
  }
}
