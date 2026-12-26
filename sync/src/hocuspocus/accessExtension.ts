import { PROTOCOL_VERSION } from "@collab/canvas-model";
import type {
  Connection,
  connectedPayload,
  Document,
  Extension,
  onAuthenticatePayload,
  onDisconnectPayload,
  onTokenSyncPayload,
} from "@hocuspocus/server";
import type { WebSocket } from "ws";
import type { Gatekeeper } from "../application/gatekeeper.js";
import type { CanvasApi, ControlMessage, Logger, Seats } from "../application/ports.js";
import type { Snapshots } from "../application/snapshots.js";
import type { AccessLevel } from "../domain/access.js";
import { CloseCode } from "../domain/closeCodes.js";
import { DOCUMENT_EVENTS, type DocumentEventType } from "../domain/messages.js";
import { Refusal } from "../domain/refusal.js";
import type { Session } from "../domain/session.js";
import { revocations, revocationTime } from "../metrics.js";
import type { PersistenceExtension } from "./persistenceExtension.js";
import {
  type Context,
  contextOf,
  end,
  type Opening,
  type Rooms,
  sessionOf,
  tell,
  askForMissing,
} from "./rooms.js";

/** How long before a token expires we ask the client for a new one, and how long after we wait. */
const TOKEN_MARGIN_S = 60;

export interface AccessIntervals {
  tokenCheckMs: number;
  seatRenewalMs: number;
  recheckMs: number;
}

export interface AccessParts {
  gatekeeper: Gatekeeper;
  canvas: CanvasApi;
  seats: Seats;
  snapshots: Snapshots;
  persistence: PersistenceExtension;
  rooms: Rooms;
  logger: Logger;
  yjsVersion: string;
  maxEditors: number;
  intervals: AccessIntervals;
}

/** Lets people in, and out again when their access ends. */
export class AccessExtension implements Extension<Context> {
  readonly extensionName = "access";
  /** The connections that are not in a room yet, so that no change can miss them. */
  private readonly openings = new Map<Opening, WebSocket>();
  /** Checks run one at a time per document: an old answer may not overtake a new one. */
  private readonly checks = new Map<string, Promise<void>>();
  private readonly timers: NodeJS.Timeout[];

  constructor(private readonly parts: AccessParts) {
    this.timers = [
      setInterval(() => this.checkTokens(), parts.intervals.tokenCheckMs),
      setInterval(() => this.renewSeats(), parts.intervals.seatRenewalMs),
    ];
  }

  async onAuthenticate({
    token,
    documentName,
    context: { socket },
    connectionConfig,
  }: onAuthenticatePayload<Context>): Promise<Partial<Context>> {
    const opening = { documentId: documentName, stale: false };
    this.openings.set(opening, socket);
    socket.once("close", () => this.openings.delete(opening));
    let session: Session;
    try {
      session = await this.parts.gatekeeper.open(documentName, token);
    } catch (error) {
      this.openings.delete(opening);
      throw this.refuse(socket, error);
    }
    if (socket.readyState !== socket.OPEN) {
      await this.parts.gatekeeper.leave(session);
      throw new Refusal(CloseCode.TryAgainLater);
    }
    socket.once("close", () => void this.parts.gatekeeper.leave(session));
    connectionConfig.readOnly = session.seat === "viewer";
    return { opening, session };
  }

  /** Hocuspocus tells the client that it may not enter, but leaves the socket open. */
  private refuse(socket: WebSocket, error: unknown): Refusal {
    let refusal: Refusal;
    if (error instanceof Refusal) {
      refusal = error;
    } else {
      this.parts.logger.error({ error: String(error) }, "could not let someone in");
      refusal = new Refusal(CloseCode.TryAgainLater);
    }
    setImmediate(() => socket.close(refusal.code, refusal.reason));
    return refusal;
  }

  /** The document cannot be loaded: nobody who waits for it can come in. */
  loadFailed(documentId: string, refusal: Refusal): void {
    for (const [opening, socket] of this.openings) {
      if (opening.documentId === documentId) this.refuse(socket, refusal);
    }
  }

  async connected({ connection }: connectedPayload<Context>): Promise<void> {
    const { opening, session } = contextOf(connection);
    this.openings.delete(opening);
    const { yjsVersion, snapshots, maxEditors, gatekeeper } = this.parts;
    tell(connection, {
      type: "server.info",
      data: {
        yjsVersion,
        protocolVersion: PROTOCOL_VERSION,
        snapshotVersion: snapshots.versionOf(connection.document),
      },
    });
    if (session.access === "EDIT" && session.seat === "viewer") {
      tell(connection, { type: "limit.editors", data: { max: maxEditors } });
    }
    if (!opening.stale) return;
    await this.inOrder(session.documentId, async () => {
      const { access } = await gatekeeper.accessOf(session.documentId, session.userId);
      await this.change(connection, access);
    }).catch((error: unknown) => this.endOrRecheck(connection, error));
  }

  async onDisconnect({ context }: onDisconnectPayload<Context>): Promise<void> {
    // Not for the rescue of a document, which has nobody behind it.
    const session = context.session as Session | undefined;
    if (session) await this.parts.gatekeeper.leave(session);
  }

  async onTokenSync({ token, connection }: onTokenSyncPayload<Context>): Promise<void> {
    const session = sessionOf(connection);
    try {
      await this.parts.gatekeeper.renew(session, token);
      await this.inOrder(session.documentId, async () => {
        const answer = await this.parts.gatekeeper.accessOf(session.documentId, session.userId);
        await this.change(connection, answer.access);
      });
    } catch (error) {
      this.endOrRecheck(connection, error);
    }
  }

  handle(message: ControlMessage): void {
    switch (message.type) {
      case "permissions-changed": {
        const { documentId, userIds } = message;
        this.markStale((it) => it.documentId === documentId);
        this.recheck(documentId, (it) => userIds?.includes(it.userId) ?? true);
        break;
      }
      case "access-changed":
        this.markStale(() => true);
        for (const { name } of this.parts.rooms.all()) {
          this.recheck(
            name,
            (it) =>
              it.workspaceId === message.workspaceId &&
              (message.userId === null || it.userId === message.userId),
          );
        }
        break;
      case "document-event":
        this.documentEvent(message.documentId, message.event, message.data);
        break;
      case "collaboration-changed":
        if (message.enabled) break;
        this.markStale(() => true);
        for (const it of this.parts.rooms.all()) void this.turnOff(it, message.workspaceId);
        break;
      default:
        message satisfies never;
    }
  }

  /** Changes may have been missed while Redis was away. */
  recheckEverything(): void {
    this.markStale(() => true);
    for (const { name } of this.parts.rooms.all()) this.recheck(name, () => true);
  }

  endEveryone(document: Document, code: CloseCode): void {
    for (const it of document.getConnections()) end(it, code);
  }

  onDestroy(): Promise<void> {
    this.timers.forEach(clearInterval);
    return Promise.resolve();
  }

  private documentEvent(documentId: string, event: string, data: Record<string, unknown>) {
    if (event === "document.deleted") this.markStale((it) => it.documentId === documentId);
    const document = this.parts.rooms.get(documentId);
    if (!document) return;
    if (event === "document.deleted") {
      this.endEveryone(document, CloseCode.DocumentDeleted);
      void this.parts.persistence.discard(document);
    } else if ((DOCUMENT_EVENTS as readonly string[]).includes(event)) {
      // Every pod hears it from Canvas, so there is no need to pass it on.
      document.broadcastStateless(JSON.stringify({ type: event as DocumentEventType, data }));
    }
  }

  private async turnOff(document: Document, workspaceId: string) {
    const affected = document
      .getConnections()
      .filter((it) => sessionOf(it).workspaceId === workspaceId);
    if (affected.length === 0) return;
    // From now on Canvas takes changes from single users, so no more of ours.
    for (const it of affected) it.readOnly = true;
    await this.parts.persistence.saveNow(document);
    for (const it of affected) end(it, CloseCode.CollaborationOff);
  }

  private markStale(which: (opening: Opening) => boolean) {
    for (const it of this.openings.keys()) if (which(it)) it.stale = true;
  }

  /** @param since when we heard of the change */
  private recheck(
    documentId: string,
    who: (session: Session) => boolean,
    since = performance.now(),
  ): void {
    const connections = () =>
      this.parts.rooms
        .get(documentId)
        ?.getConnections()
        .filter((it) => who(sessionOf(it))) ?? [];
    if (connections().length === 0) return;
    this.inOrder(documentId, async () => {
      const affected = connections();
      if (affected.length === 0) return;
      const users = [...new Set(affected.map((it) => sessionOf(it).userId))];
      const levels = await this.parts.canvas.resolveAccessOfUsers(documentId, users);
      for (const it of affected) {
        await this.change(it, levels.get(sessionOf(it).userId) ?? "NONE", since);
      }
    }).catch((error: unknown) => {
      // Someone may have lost their access, so this cannot be left at that.
      this.parts.logger.warn({ documentId, error: String(error) }, "could not check access");
      setTimeout(
        () => this.recheck(documentId, who, since),
        this.parts.intervals.recheckMs,
      ).unref();
    });
  }

  private async change(
    connection: Connection,
    access: AccessLevel,
    since = performance.now(),
  ): Promise<void> {
    const { document } = connection;
    const session = sessionOf(connection);
    if (!document.hasConnection(connection)) return;
    if (access === "NONE") {
      end(connection, CloseCode.NoAccess);
      revoked(since);
      return;
    }
    // Before anything that takes time.
    const couldNotEdit = connection.readOnly;
    if (access === "VIEW") {
      if (session.access === "EDIT") revoked(since);
      connection.readOnly = true;
    }
    const changed = await this.parts.gatekeeper.apply(session, access);
    connection.readOnly = session.seat === "viewer";
    if (!document.hasConnection(connection)) {
      await this.parts.gatekeeper.leave(session);
      return;
    }
    if (couldNotEdit && !connection.readOnly) askForMissing(connection);
    if (!changed) return;
    if (access === "EDIT" && connection.readOnly) {
      tell(connection, { type: "limit.editors", data: { max: this.parts.maxEditors } });
    } else {
      tell(connection, { type: "access.changed", data: { access } });
    }
  }

  /** Whoever is in stays in while Canvas or Redis is away. */
  private endOrRecheck(connection: Connection, error: unknown): void {
    if (error instanceof Refusal && error.code !== CloseCode.TryAgainLater) {
      end(connection, error.code, error.reason);
      return;
    }
    const { documentId, id } = sessionOf(connection);
    if (!(error instanceof Refusal)) {
      this.parts.logger.error({ documentId, error: String(error) }, "could not check access");
    }
    setTimeout(
      () => this.recheck(documentId, (it) => it.id === id),
      this.parts.intervals.recheckMs,
    ).unref();
  }

  private inOrder(documentId: string, work: () => Promise<void>): Promise<void> {
    const mine = (this.checks.get(documentId) ?? Promise.resolve()).then(work, work);
    this.checks.set(documentId, mine);
    const done = () => {
      if (this.checks.get(documentId) === mine) this.checks.delete(documentId);
    };
    mine.then(done, done);
    return mine;
  }

  private connections(): Connection[] {
    return this.parts.rooms.all().flatMap((it) => it.getConnections());
  }

  private checkTokens() {
    const now = Date.now() / 1_000;
    for (const it of this.connections()) {
      const { expiresAt } = sessionOf(it);
      if (expiresAt < now - TOKEN_MARGIN_S) end(it, CloseCode.Unauthenticated);
      else if (expiresAt < now + TOKEN_MARGIN_S) it.requestToken();
    }
  }

  private renewSeats() {
    this.parts.seats.renew(this.connections().map(sessionOf)).catch((error: unknown) => {
      this.parts.logger.warn({ error: String(error) }, "could not renew the seats");
    });
  }
}

function revoked(since: number) {
  revocations.add(1);
  revocationTime.record((performance.now() - since) / 1_000);
}
