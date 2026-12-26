import { Refusal } from "./refusal.js";

/** Lets a few through at the same time. The others wait in line, and too many are sent away. */
export class Slots {
  #free: number;
  readonly #waiting = new Set<() => void>();

  constructor(
    private readonly count: number,
    private readonly maxWaiting: number,
  ) {
    this.#free = count;
  }

  get waiting() {
    return this.#waiting.size;
  }

  get used() {
    return this.count - this.#free;
  }

  /** @param signal gives up the place in the line */
  async use<T>(signal: AbortSignal, work: () => Promise<T>): Promise<T> {
    await this.#take(signal);
    try {
      return await work();
    } finally {
      const [next] = this.#waiting;
      if (next) next();
      else this.#free++;
    }
  }

  #take(signal: AbortSignal): Promise<void> | void {
    signal.throwIfAborted();
    if (this.#free > 0) {
      this.#free--;
      return;
    }
    if (this.#waiting.size >= this.maxWaiting) throw new Refusal("BUSY");
    return new Promise((resolve, reject) => {
      const done = () => {
        this.#waiting.delete(enter);
        signal.removeEventListener("abort", leave);
      };
      const enter = () => {
        done();
        resolve();
      };
      const leave = () => {
        done();
        reject(signal.reason as Error);
      };
      this.#waiting.add(enter);
      signal.addEventListener("abort", leave);
    });
  }
}
