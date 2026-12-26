import type { Redis } from "ioredis";
import { PREFIX, redisAnswer, type RedisSubscriptions } from "./redis.js";

/** What a message between pods is about. It comes after the id of the pod that sent it. */
export const Frame = { Update: 0, Awareness: 1, AskAwareness: 2, Stateless: 3, Echo: 4 } as const;
export type Frame = (typeof Frame)[keyof typeof Frame];

const POD_ID_BYTES = 8;

export const fanChannel = (documentId: string) => `${PREFIX}canvas:fan:${documentId}`;

export function frameHeader(podId: Buffer, kind: Frame): Buffer {
  if (podId.length !== POD_ID_BYTES) throw new Error("A pod id has 8 bytes");
  return Buffer.concat([podId, Buffer.from([kind])]);
}

/**
 * Carries what clients of one pod do to the pods that have the same document open. Updates are
 * published by RedisUpdateLog, together with their entry in the log.
 */
export class RedisRelay {
  constructor(
    private readonly redis: Redis,
    private readonly subscriptions: RedisSubscriptions,
    private readonly podId: Buffer,
  ) {}

  /** May get lost, like everything on a channel. */
  publish(documentId: string, kind: Exclude<Frame, 0>, body: Uint8Array | string): void {
    const message = Buffer.concat([frameHeader(this.podId, kind), Buffer.from(body)]);
    this.redis.publish(fanChannel(documentId), message).catch(() => undefined);
  }

  listen(documentId: string, handler: (kind: number, body: Buffer) => void): Promise<void> {
    return this.subscriptions.listen(fanChannel(documentId), this.fromOthers(handler));
  }

  /** For what a pod listens to from its start, also when Redis is not there yet. */
  always(documentId: string, handler: (kind: number, body: Buffer) => void): void {
    this.subscriptions.always(fanChannel(documentId), this.fromOthers(handler));
  }

  /** How many pods listen, with this one. */
  async listeners(documentId: string): Promise<number> {
    const answer = await redisAnswer("numsub", () =>
      this.redis.pubsub("NUMSUB", fanChannel(documentId)),
    );
    return Number(answer[1]);
  }

  forget(documentId: string): Promise<void> {
    return this.subscriptions.forget(fanChannel(documentId));
  }

  whenBack(callback: () => void): void {
    this.subscriptions.whenBack(callback);
  }

  private fromOthers(handler: (kind: number, body: Buffer) => void) {
    return (message: Buffer) => {
      if (message.subarray(0, POD_ID_BYTES).equals(this.podId)) return;
      handler(message[POD_ID_BYTES] ?? -1, message.subarray(POD_ID_BYTES + 1));
    };
  }
}
