import { createNode, ensurePage, FIRST_PAGE, type NewNode } from "@collab/canvas-model";
import { vi } from "vitest";
import * as Y from "yjs";
import { createStore } from "zustand/vanilla";
import { Commands } from "@/features/canvas/commands";
import { createEditorStore, openPage } from "@/features/canvas/editorState";
import { Interaction, type Keys } from "@/features/canvas/interaction/Interaction";
import { CanvasSession } from "@/features/canvas/session/CanvasSession";
import type { TransportEvent } from "@/features/canvas/session/transport";
import { ADA, id } from "../chat/samples";

/** Ada with a canvas open, and a server that does what the test says. */
export function openCanvas(access: "EDIT" | "VIEW" = "EDIT") {
  const status = createStore(() => ({ online: true, saved: true }));
  const disconnect = vi.fn(() => Promise.resolve());
  let tell: (event: TransportEvent) => void = () => undefined;
  const session = new CanvasSession(
    { id: id(1), title: "Plan", myAccess: access },
    { id: ADA, name: "Ada" },
    ({ onEvent }) => {
      tell = onEvent;
      return { status, connect: () => undefined, flush: () => Promise.resolve(), disconnect };
    },
  );
  // Someone else made the page.
  Y.applyUpdate(session.doc, stateWith(ensurePage));
  const editor = createEditorStore();
  openPage(editor, FIRST_PAGE);
  const commands = new Commands(session, editor);
  const send = vi.fn();
  const interaction = new Interaction(session, editor, commands, { send }, () => 1);
  return { session, editor, commands, interaction, send, status, disconnect, tell };
}

export function stateWith(change: (doc: Y.Doc) => void): Uint8Array {
  const doc = new Y.Doc();
  change(doc);
  return Y.encodeStateAsUpdate(doc);
}

export const add = (session: CanvasSession, more: Partial<NewNode> = {}) =>
  session.edit((doc) =>
    createNode(doc, {
      type: "rect",
      pageId: FIRST_PAGE,
      x: 0,
      y: 0,
      width: 100,
      height: 100,
      ...more,
    }),
  ) ?? "";

const NONE: Keys = { shift: false, ctrl: false };

/** Presses, moves in two steps, and lets go. */
export function drag(
  interaction: Interaction,
  from: [number, number],
  to: [number, number],
  keys: Partial<Keys> = {},
) {
  const all = { ...NONE, ...keys };
  const [a, b] = [from, to].map(([x, y]) => ({ x, y })) as [
    { x: number; y: number },
    { x: number; y: number },
  ];
  interaction.down(a, all);
  interaction.move({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 }, all);
  interaction.move(b, all);
  interaction.up(b, all);
}

export const click = (interaction: Interaction, at: [number, number], keys: Partial<Keys> = {}) =>
  drag(interaction, at, at, keys);

export const workspace = {
  id: id(1),
  name: "Acme",
  slug: "acme",
  role: "MEMBER" as const,
  legalHold: false,
};
export const canvas = {
  id: id(1),
  workspaceId: id(1),
  title: "Plan",
  ownerId: ADA,
  myAccess: "EDIT" as const,
  canShare: true,
  canManage: true,
  collaborationEnabled: false,
  snapshotVersion: 1,
  sizeBytes: 1,
  lastEditedAt: "2026-12-26T10:00:00Z",
};
