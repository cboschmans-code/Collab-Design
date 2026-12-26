import { randomUUID } from "node:crypto";
import { type AccessLevel, admit } from "../domain/access.js";
import { CloseCode } from "../domain/closeCodes.js";
import { Refusal } from "../domain/refusal.js";
import type { Session } from "../domain/session.js";
import {
  type CanvasApi,
  type Seats,
  type TokenVerifier,
  Unavailable,
  type VerifiedToken,
} from "./ports.js";

/** One spelling per document, or the same canvas would be open twice. */
const DOCUMENT_ID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;

/** Decides who may open a document, and whether they can edit it. */
export class Gatekeeper {
  constructor(
    private readonly tokens: TokenVerifier,
    private readonly canvas: CanvasApi,
    private readonly seats: Seats,
    private readonly limits: { editors: number; viewers: number },
  ) {}

  /** Rejects with a Refusal for who may not come in. */
  async open(documentId: string, token: string): Promise<Session> {
    if (!DOCUMENT_ID.test(documentId)) throw new Refusal(CloseCode.DocumentDeleted);
    const user = await this.verify(token);
    const { access, workspaceId } = await this.accessOf(documentId, user.userId);
    const session: Session = {
      id: randomUUID(),
      documentId,
      ...user,
      workspaceId,
      access,
      seat: "viewer",
    };
    if (access === "EDIT" && (await this.takeEditorSeat(session))) return session;
    const seated = await orTryLater(this.seats.take(session, this.limits.viewers));
    if (!seated) throw new Refusal(CloseCode.NoAccess, "limit.viewers");
    return session;
  }

  /** What Canvas says now, whether or not anyone told us of a change. */
  async accessOf(documentId: string, userId: string) {
    const decision = await orTryLater(this.canvas.resolveAccess(documentId, userId));
    const admission = admit(decision);
    if (!admission.admitted) throw new Refusal(admission.closeCode);
    return {
      access: admission.readOnly ? ("VIEW" as const) : ("EDIT" as const),
      workspaceId: decision.workspaceId ?? "",
    };
  }

  /** Accepts a newer token on an open connection. */
  async renew(session: Session, token: string): Promise<void> {
    const user = await this.verify(token);
    if (user.userId !== session.userId) throw new Refusal(CloseCode.Unauthenticated);
    session.expiresAt = user.expiresAt;
  }

  /** Changes the seat to what goes with the access. True when anything changed. */
  async apply(session: Session, access: AccessLevel): Promise<boolean> {
    if (access === "NONE") throw new Refusal(CloseCode.NoAccess);
    const before = `${session.access} ${session.seat}`;
    session.access = access;
    if (access === "EDIT" && session.seat === "viewer") {
      const watching = { ...session };
      if (await this.takeEditorSeat(session)) await this.leave(watching);
    } else if (access === "VIEW" && session.seat === "editor") {
      const editing = { ...session };
      // First, so that no edit gets through while Redis answers.
      session.seat = "viewer";
      await this.leave(editing);
      // Whoever is already here may stay, also when the seats for viewers are taken.
      await this.seats.take(session, Infinity).catch(() => false);
    }
    return before !== `${session.access} ${session.seat}`;
  }

  /** Never fails: the seat is free again after a minute anyway. */
  async leave(session: Session): Promise<void> {
    await this.seats.release(session).catch(() => undefined);
  }

  private async takeEditorSeat(session: Session): Promise<boolean> {
    const taken = await orTryLater(
      this.seats.take({ ...session, seat: "editor" }, this.limits.editors),
    );
    if (taken) session.seat = "editor";
    return taken;
  }

  private async verify(token: string): Promise<VerifiedToken> {
    const user = await orTryLater(this.tokens.verify(token));
    if (!user) throw new Refusal(CloseCode.Unauthenticated);
    return user;
  }
}

async function orTryLater<T>(answer: Promise<T>): Promise<T> {
  try {
    return await answer;
  } catch (error) {
    if (error instanceof Unavailable) throw new Refusal(CloseCode.TryAgainLater);
    throw error;
  }
}
