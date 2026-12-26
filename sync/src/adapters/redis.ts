import { Redis } from "ioredis";
import type { Config } from "../config.js";
import { type Logger, Unavailable } from "../application/ports.js";
import { timeRedis } from "../metrics.js";

/** Every key and channel of the system starts with this. */
export const PREFIX = "collab:";

/** Makes a new connection to Redis. Tests have one without Sentinel. */
export type ConnectRedis = () => Redis;

/** Commands fail at once while Redis is away, so that nobody waits for an edit that is not safe. */
export const REDIS_OPTIONS = {
  enableOfflineQueue: false,
  maxRetriesPerRequest: 0,
  commandTimeout: 5_000,
  // RedisSubscriptions does it, because it has to know when it is done.
  autoResubscribe: false,
  retryStrategy: (attempt: number) => Math.min(attempt * 100, 2_000),
} as const;

export const connectThroughSentinel = (config: Config): ConnectRedis => {
  return () =>
    new Redis({
      ...REDIS_OPTIONS,
      sentinels: config.REDIS_SENTINELS,
      name: config.REDIS_MASTER,
      ...(config.REDIS_PASSWORD ? { password: config.REDIS_PASSWORD } : {}),
    });
};

export async function redisAnswer<T>(op: string, work: () => Promise<T>): Promise<T> {
  try {
    return await timeRedis(op, work);
  } catch (error) {
    throw new Unavailable(`Redis: ${String(error)}`, { cause: error });
  }
}

type Handler = (message: Buffer) => void;

/** One connection for everything that this pod listens to. */
export class RedisSubscriptions {
  private readonly handlers = new Map<string, Handler>();
  private readonly onReturn: (() => void)[] = [];
  private startedBefore = false;
  private listening = false;

  constructor(
    private readonly redis: Redis,
    private readonly logger: Logger,
  ) {
    redis.on("error", (error: Error) => logger.warn({ error: error.message }, "redis"));
    redis.on("close", () => (this.listening = false));
    redis.on("ready", () => void this.start());
    redis.on("messageBuffer", (channel: Buffer, message: Buffer) => {
      try {
        this.handlers.get(channel.toString())?.(message);
      } catch (error) {
        logger.error({ channel: channel.toString(), error: String(error) }, "bad message");
      }
    });
  }

  /** Redis keeps nothing for who was away: this is the moment to catch up. */
  whenBack(callback: () => void): void {
    this.onReturn.push(callback);
  }

  isListening(): boolean {
    return this.listening;
  }

  async listen(channel: string, handler: Handler): Promise<void> {
    this.handlers.set(channel, handler);
    try {
      await redisAnswer("subscribe", () => this.redis.subscribe(channel));
    } catch (error) {
      this.handlers.delete(channel);
      throw error;
    }
  }

  /** For channels that a pod always listens to, also when Redis is not there yet. */
  always(channel: string, handler: Handler): void {
    this.handlers.set(channel, handler);
    if (this.redis.status === "ready") void this.start();
  }

  async forget(channel: string): Promise<void> {
    this.handlers.delete(channel);
    // Without a connection, there is nothing to end.
    await this.redis.unsubscribe(channel).catch(() => undefined);
  }

  close(): void {
    this.redis.disconnect();
  }

  private async start() {
    try {
      const channels = [...this.handlers.keys()];
      if (channels.length > 0) await this.redis.subscribe(...channels);
      this.listening = true;
      if (this.startedBefore) this.onReturn.forEach((it) => it());
      this.startedBefore = true;
    } catch (error) {
      // Connect again, and try it then.
      this.logger.warn({ error: String(error) }, "could not subscribe");
      this.redis.disconnect(true);
    }
  }
}
