import type { Redis } from "ioredis";
import type { SeatHolder, Seats } from "../application/ports.js";
import { PREFIX, redisAnswer } from "./redis.js";

const HELD_MS = 60_000;

/** One script, so that two people cannot both take the last seat. The clock is that of Redis. */
const TAKE = `
local time = redis.call('TIME')
local now = time[1] * 1000 + math.floor(time[2] / 1000)
redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
if not redis.call('ZSCORE', KEYS[1], ARGV[1])
  and ARGV[3] == '0'
  and redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[4]) then
  return 0
end
redis.call('ZADD', KEYS[1], now + ARGV[2], ARGV[1])
redis.call('PEXPIRE', KEYS[1], ARGV[2])
return 1`;

interface WithTake {
  takeSeat(key: string, id: string, heldMs: number, always: 0 | 1, max: number): Promise<number>;
}

const keyOf = ({ documentId, seat }: SeatHolder) => `${PREFIX}canvas:${seat}s:${documentId}`;

/** A sorted set per document and kind of seat: connection id, and when the seat is free again. */
export class RedisSeats implements Seats {
  private readonly script: WithTake;

  constructor(private readonly redis: Redis) {
    redis.defineCommand("takeSeat", { numberOfKeys: 1, lua: TAKE });
    this.script = redis as unknown as WithTake;
  }

  async take(holder: SeatHolder, max: number): Promise<boolean> {
    const always = Number.isFinite(max) ? 0 : 1;
    const limit = always ? 0 : max;
    const taken = await redisAnswer("take-seat", () =>
      this.script.takeSeat(keyOf(holder), holder.id, HELD_MS, always, limit),
    );
    return taken === 1;
  }

  async release(holder: SeatHolder): Promise<void> {
    await redisAnswer("release-seat", () => this.redis.zrem(keyOf(holder), holder.id));
  }

  async renew(holders: SeatHolder[]): Promise<void> {
    await Promise.all(holders.map((it) => this.take(it, Infinity)));
  }
}
