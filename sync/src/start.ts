import type { ConnectRedis } from "./adapters/redis.js";
import type { Config } from "./config.js";
import type { Intervals, SyncService } from "./service.js";
import { startTelemetry, type Telemetry } from "./telemetry.js";

export interface StartOptions {
  connect?: () => Promise<ConnectRedis>;
  intervals?: Partial<Intervals>;
}

/**
 * Starts the telemetry and then the service. Import nothing here, or in main.ts, that leads to
 * metrics.ts, except as a type: metrics that are made before the telemetry starts go nowhere.
 */
export async function start(
  config: Config,
  { connect = () => throughSentinel(config), intervals = {} }: StartOptions = {},
): Promise<{ service: SyncService; telemetry: Telemetry }> {
  const telemetry = startTelemetry(config);
  const { startSync } = await import("./service.js");
  const { metrics, log } = telemetry;
  const service = await startSync(config, await connect(), log, { metrics, intervals });
  return { service, telemetry };
}

async function throughSentinel(config: Config): Promise<ConnectRedis> {
  const { connectThroughSentinel } = await import("./adapters/redis.js");
  return connectThroughSentinel(config);
}
