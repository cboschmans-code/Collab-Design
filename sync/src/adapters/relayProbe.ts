import { randomBytes } from "node:crypto";
import type { Logger, UpdateLog } from "../application/ports.js";
import { probeFailures, relayLatency } from "../metrics.js";
import { Frame, type RedisRelay } from "./redisRelay.js";
import { PROBE_ID } from "./redisUpdateLog.js";

const WAIT_MS = 5_000;

/**
 * Measures how long an update takes to other pods, also when nobody edits. It goes through the log
 * and the relay like the update of a person, and the other pods send it back. So this is the way
 * there and back, through the event loops of both: a little more than what people notice.
 */
export class RelayProbe {
  private readonly timer: NodeJS.Timeout;
  /** When each probe left, and whether it has been answered. */
  private readonly sent = new Map<string, { at: number; answered: boolean }>();

  constructor(
    private readonly log: UpdateLog,
    private readonly relay: RedisRelay,
    private readonly logger: Logger,
    everyMs: number,
  ) {
    relay.always(PROBE_ID, (kind, body) => {
      if (kind === Frame.Update) relay.publish(PROBE_ID, Frame.Echo, body);
      else if (kind === Frame.Echo) this.answered(body.toString("hex"));
    });
    this.timer = setInterval(() => void this.send(), everyMs);
  }

  stop(): void {
    clearInterval(this.timer);
  }

  private async send() {
    try {
      if ((await this.relay.listeners(PROBE_ID)) < 2) return;
      const probe = randomBytes(8);
      const key = probe.toString("hex");
      this.sent.set(key, { at: performance.now(), answered: false });
      setTimeout(() => {
        if (!this.sent.get(key)?.answered) probeFailures.add(1);
        this.sent.delete(key);
      }, WAIT_MS).unref();
      const { id } = await this.log.append(PROBE_ID, "", probe);
      await this.log.trimThrough(PROBE_ID, id);
    } catch (error) {
      this.logger.warn({ error: String(error) }, "could not measure the relay");
    }
  }

  /** Every other pod answers. */
  private answered(key: string) {
    const probe = this.sent.get(key);
    if (!probe) return; // of another pod, or too late
    probe.answered = true;
    relayLatency.record((performance.now() - probe.at) / 1_000);
  }
}
