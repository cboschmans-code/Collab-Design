import { type Attributes, metrics, SpanStatusCode, trace } from "@opentelemetry/api";

/** Without telemetry.ts, such as in most tests, none of this does anything. */
const meter = metrics.getMeter("canvas-sync");
const tracer = trace.getTracer("canvas-sync");

/**
 * The unit is in the name as well: the collector adds it for Prometheus when it is not there, but our
 * own /metrics does not.
 */
const seconds = (name: string, description: string, boundaries: number[]) =>
  meter.createHistogram(name, {
    description,
    unit: "s",
    advice: { explicitBucketBoundaries: boundaries },
  });
const FAST = [0.001, 0.0025, 0.005, 0.01, 0.025, 0.05, 0.1, 0.2, 0.3, 0.5, 1, 2.5, 5];
const SLOW = [0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1, 2.5, 5, 10, 30];

export const updates = meter.createCounter("sync.updates", {
  description: "Updates that are in the log",
});
export const updateBytes = meter.createHistogram("sync.update.bytes", {
  description: "Size of one update",
  unit: "By",
  advice: { explicitBucketBoundaries: [64, 256, 1_024, 4_096, 16_384, 65_536, 1_048_576] },
});
export const readOnlyDrops = meter.createCounter("sync.readonly.drops", {
  description: "Updates of people who may only look",
});
export const snapshotFailures = meter.createCounter("sync.snapshot.failures", {
  description: "Snapshots that were not stored. They are tried again",
});
export const snapshotConflicts = meter.createCounter("sync.snapshot.conflicts", {
  description: "Times that another pod had stored a snapshot first",
});
export const projectionFailures = meter.createCounter("sync.projection.failures", {
  description: "Snapshots without a projection: search and thumbnails do not see those",
});
export const revocations = meter.createCounter("sync.access.revocations", {
  description: "Connections that lost their access, or may only look from now on",
});
export const revocationTime = seconds(
  "sync.revocation.latency.seconds",
  "From hearing of a change to acting on it",
  SLOW,
);
export const probeFailures = meter.createCounter("sync.relay.probe.failures", {
  description: "Probes that no other pod answered, although there is one",
});
export const relayLatency = seconds(
  "sync.relay.latency.seconds",
  "From logging an update to the answer of another pod that has it",
  FAST,
);
const snapshotTime = seconds("sync.snapshot.seconds", "Making and storing a snapshot", SLOW);
const canvasTime = seconds("sync.canvas.api.seconds", "Calls to Canvas, with the retries", SLOW);
const redisTime = seconds("sync.redis.seconds", "Commands to Redis", FAST);

export const timeSnapshot = <T>(documentId: string, work: () => Promise<T>) =>
  timed(snapshotTime, "snapshot", {}, work, { documentId });
export const timeCanvas = <T>(call: string, work: () => Promise<T>) =>
  timed(canvasTime, `canvas ${call}`, { call }, work);
export const timeRedis = <T>(op: string, work: () => Promise<T>) =>
  timed(redisTime, null, { op }, work);

/** The numbers that are looked at when someone asks for them. */
export function observe(look: () => Gauges): () => void {
  const connections = meter.createObservableGauge("sync.connections", {
    description: "Open connections to documents",
  });
  const documents = meter.createObservableGauge("sync.documents.loaded", {
    description: "Documents in memory",
  });
  const oldest = meter.createObservableGauge("sync.oldest.unsnapshotted.seconds", {
    description: "Age of the oldest edit that is in no snapshot",
    unit: "s",
  });
  const gauges = [connections, documents, oldest];
  const report: Parameters<typeof meter.addBatchObservableCallback>[0] = (result) => {
    const now = look();
    result.observe(connections, now.editing, { access: "edit" });
    result.observe(connections, now.watching, { access: "view" });
    result.observe(documents, now.documents);
    result.observe(oldest, now.oldestUnsavedMs / 1_000);
  };
  meter.addBatchObservableCallback(report, gauges);
  return () => meter.removeBatchObservableCallback(report, gauges);
}

export interface Gauges {
  editing: number;
  watching: number;
  documents: number;
  oldestUnsavedMs: number;
}

/** @param more only for the span: a metric with an id in it would have no end of series */
async function timed<T>(
  histogram: ReturnType<typeof seconds>,
  span: string | null,
  attributes: Attributes,
  work: () => Promise<T>,
  more: Attributes = {},
): Promise<T> {
  const start = performance.now();
  const measured = async () => {
    let outcome = "error";
    try {
      const result = await work();
      outcome = "ok";
      return result;
    } finally {
      histogram.record((performance.now() - start) / 1_000, { ...attributes, outcome });
    }
  };
  if (span === null) return measured();
  return tracer.startActiveSpan(span, { attributes: { ...attributes, ...more } }, async (it) => {
    try {
      return await measured();
    } catch (error) {
      it.setStatus({ code: SpanStatusCode.ERROR, message: String(error) });
      throw error;
    } finally {
      it.end();
    }
  });
}
