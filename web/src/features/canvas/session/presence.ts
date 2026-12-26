import type { Awareness } from "y-protocols/awareness";
import { z } from "zod";
import { personColour } from "@/shared/lib";

const id = z.string().max(64);
const coordinate = z.number().min(-10_000_000).max(10_000_000);

/** What others tell about themselves. Their browser can send anything, so each part is checked. */
const presence = z.object({
  user: z.object({ id: z.string(), name: z.string() }),
  cursor: z.object({ pageId: id, x: coordinate, y: coordinate }).nullish().catch(null),
  selection: z.array(id).max(5_000).catch([]).default([]),
  viewport: z
    .object({ pageId: id, x: coordinate, y: coordinate, zoom: z.number().min(0.01).max(100) })
    .nullish()
    .catch(null),
  drag: z
    .object({ nodeIds: z.array(id).max(5_000), dx: coordinate, dy: coordinate })
    .nullish()
    .catch(null),
});

export type Presence = z.infer<typeof presence>;
/** Someone who has this canvas open in one window. */
export type Peer = Presence & { client: number; colour: string };

const EVERY_MS = 50;

/** Tells others where we are, at most 20 times per second. */
export class PresenceSender {
  readonly #awareness: Awareness;
  #waiting: Partial<Presence> = {};
  #timer: ReturnType<typeof setTimeout> | undefined;
  #last = 0;

  constructor(awareness: Awareness, user: { id: string; name: string }) {
    this.#awareness = awareness;
    awareness.setLocalState({ user: { ...user, color: personColour(user.id) }, selection: [] });
  }

  send(change: Partial<Omit<Presence, "user">>) {
    Object.assign(this.#waiting, change);
    this.#timer ??= setTimeout(
      () => this.#flush(),
      Math.max(this.#last + EVERY_MS - Date.now(), 0),
    );
  }

  stop() {
    clearTimeout(this.#timer);
  }

  #flush() {
    this.#timer = undefined;
    this.#last = Date.now();
    const state = this.#awareness.getLocalState();
    if (state) this.#awareness.setLocalState({ ...state, ...this.#waiting });
    this.#waiting = {};
  }
}

export function peersOf(awareness: Awareness): Peer[] {
  const peers: Peer[] = [];
  for (const [client, state] of awareness.getStates()) {
    if (client === awareness.clientID) continue;
    const parsed = presence.safeParse(state);
    if (parsed.success) {
      peers.push({ ...parsed.data, client, colour: personColour(parsed.data.user.id) });
    }
  }
  return peers.sort((a, b) => a.client - b.client);
}
