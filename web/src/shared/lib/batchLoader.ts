const WAIT_MS = 20;

/** Collects the ids that are asked for at about the same time into one request. */
export function batchLoader<T>(
  fetchMany: (ids: string[]) => Promise<Map<string, T>>,
  maxIds: number,
): (id: string) => Promise<T | null> {
  let waiting = new Map<string, PromiseWithResolvers<T | null>>();

  async function send(batch: typeof waiting) {
    try {
      const found = await fetchMany([...batch.keys()]);
      for (const [id, { resolve }] of batch) resolve(found.get(id) ?? null);
    } catch (error) {
      for (const { reject } of batch.values()) reject(error);
    }
  }

  function flush() {
    const batch = waiting;
    waiting = new Map();
    if (batch.size > 0) void send(batch);
  }

  return (id) => {
    let entry = waiting.get(id);
    if (!entry) {
      entry = Promise.withResolvers<T | null>();
      waiting.set(id, entry);
      if (waiting.size === 1) setTimeout(flush, WAIT_MS);
      if (waiting.size === maxIds) flush();
    }
    return entry.promise;
  };
}
