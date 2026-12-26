import type { Redis } from "ioredis";
import type { LogEntry, UpdateLog } from "../application/ports.js";
import { PREFIX, redisAnswer } from "./redis.js";
import { fanChannel, Frame, frameHeader } from "./redisRelay.js";

/** Stands for no document. RelayProbe logs updates to it. */
export const PROBE_ID = "00000000-0000-0000-0000-000000000000";

const STREAMS = `${PREFIX}canvas:stream:`;
const keyOf = (documentId: string) => STREAMS + documentId;

/** A safety net: PersistenceExtension stores what is left behind long before. */
const TTL_MS = 7 * 24 * 60 * 60 * 1_000;

/**
 * A script, because the update may only go out when it is in the log. In a pipeline or transaction,
 * Redis would publish it also when it refuses the entry, such as when its memory is full.
 */
const APPEND = `
local id = redis.call('XADD', KEYS[1], '*', 'u', ARGV[1], 'e', ARGV[2])
redis.call('PEXPIRE', KEYS[1], ARGV[3])
redis.call('PUBLISH', ARGV[4], ARGV[5] .. ARGV[1])
return {id, redis.call('XLEN', KEYS[1])}`;

interface WithAppend {
  appendUpdate(
    key: string,
    update: Buffer,
    editorId: string,
    ttlMs: number,
    channel: string,
    header: Buffer,
  ): Promise<[id: string, entries: number]>;
}

export class RedisUpdateLog implements UpdateLog {
  private readonly header: Buffer;
  private readonly script: WithAppend;

  constructor(
    private readonly redis: Redis,
    podId: Buffer,
  ) {
    this.header = frameHeader(podId, Frame.Update);
    redis.defineCommand("appendUpdate", { numberOfKeys: 1, lua: APPEND });
    this.script = redis as unknown as WithAppend;
  }

  async append(documentId: string, editorId: string, update: Uint8Array) {
    const [id, entries] = await redisAnswer("append", () =>
      this.script.appendUpdate(
        keyOf(documentId),
        Buffer.from(update.buffer, update.byteOffset, update.byteLength),
        editorId,
        TTL_MS,
        fanChannel(documentId),
        this.header,
      ),
    );
    return { id, entries };
  }

  async read(documentId: string): Promise<LogEntry[]> {
    const entries = await redisAnswer("read", () =>
      this.redis.xrangeBuffer(keyOf(documentId), "-", "+"),
    );
    return entries.map(([id, fields]) => {
      const entry: LogEntry = { id: id.toString(), update: Buffer.alloc(0), editorId: "" };
      for (let it = 0; it + 1 < fields.length; it += 2) {
        const [name, value] = [fields[it]?.toString(), fields[it + 1] as Buffer];
        if (name === "u") entry.update = value;
        if (name === "e") entry.editorId = value.toString();
      }
      return entry;
    });
  }

  async oldest(documentIds: string[]): Promise<Map<string, string | null>> {
    const work = this.redis.pipeline();
    for (const it of documentIds) work.xrange(keyOf(it), "-", "+", "COUNT", 1);
    const answers = (await redisAnswer("oldest", () => work.exec())) ?? [];
    const found = new Map<string, string | null>();
    documentIds.forEach((documentId, index) => {
      const [error, entries] = answers[index] ?? [];
      // Without an answer we know nothing about it.
      if (!error) found.set(documentId, (entries as [string, string[]][])[0]?.[0] ?? null);
    });
    return found;
  }

  /**
   * Leaves the stream itself, also when it is empty: Redis then gives every later entry a higher id,
   * even when its clock is set back. Canvas takes a snapshot with an id that it knows for a repeat.
   */
  async trimThrough(documentId: string, id: string): Promise<void> {
    const [ms = "0", sequence = "0"] = id.split("-");
    const next = `${ms}-${Number(sequence) + 1}`;
    await redisAnswer("trim", () => this.redis.xtrim(keyOf(documentId), "MINID", next));
  }

  async drop(documentId: string): Promise<void> {
    await redisAnswer("drop", () => this.redis.del(keyOf(documentId)));
  }

  async *documents(): AsyncIterable<string> {
    let cursor = "0";
    do {
      const [next, keys] = await redisAnswer("scan", () =>
        this.redis.scan(cursor, "MATCH", `${STREAMS}*`, "COUNT", 500),
      );
      for (const key of keys) {
        const documentId = key.slice(STREAMS.length);
        if (documentId !== PROBE_ID) yield documentId;
      }
      cursor = next;
    } while (cursor !== "0");
  }
}
