/** Over the soft limit of the Canvas module, people are warned; it stores twice as much. */
export const SOFT_LIMIT_BYTES = 10 * 1024 * 1024;
const WARN_FROM = 0.8;

const RETRY_MS = [2_000, 5_000, 15_000];
const LAST_RETRY_MS = 30_000;

export const isLarge = (stateBytes: number) => stateBytes > SOFT_LIMIT_BYTES * WARN_FROM;

export const retryDelay = (failures: number) => RETRY_MS[failures - 1] ?? LAST_RETRY_MS;

/** Ids of stream entries: `<milliseconds>-<sequence>`. */
export function isAtOrBefore(id: string, other: string): boolean {
  const [ms = 0, sequence = 0] = id.split("-").map(Number);
  const [otherMs = 0, otherSequence = 0] = other.split("-").map(Number);
  return ms < otherMs || (ms === otherMs && sequence <= otherSequence);
}

/** When Redis added the entry. */
export const timeOf = (id: string) => parseInt(id, 10);

export const ageOf = (id: string, now: number) => now - timeOf(id);
