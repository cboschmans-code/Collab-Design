import { context, metrics, propagation, SpanKind, trace } from "@opentelemetry/api";
import type { IncomingHttpHeaders } from "node:http";
import { CODES, UNKNOWN } from "./refusal.js";

const meter = metrics.getMeter("canvas-render");
const tracer = trace.getTracer("canvas-render");

/** The unit is in the name as well, so that /metrics and the collector show the same. */
export const renderTime = meter.createHistogram("render.seconds", {
  description: "From the question to the file, with the time in the line",
  unit: "s",
  advice: { explicitBucketBoundaries: [0.25, 0.5, 1, 2, 4, 8, 15, 30, 60] },
});
export const failures = meter.createCounter("render.failures", {
  description: "Canvases that were not drawn",
});
export const browserEnds = meter.createCounter("render.browser.ends", {
  description: "Times that the browser stopped by itself, or was stopped because it hung",
});
// Prometheus only sees something increase that was there before.
for (const code of [...CODES, UNKNOWN]) failures.add(0, { code });
browserEnds.add(0);

/** The numbers that are looked at when someone asks for them. */
export function observe(look: () => { drawing: number; waiting: number }): () => void {
  const canvases = meter.createObservableGauge("render.canvases", {
    description: "Canvases that are drawn now, and that wait in line",
  });
  const report: Parameters<typeof canvases.addCallback>[0] = (result) => {
    const { drawing, waiting } = look();
    result.observe(drawing, { state: "drawing" });
    result.observe(waiting, { state: "waiting" });
  };
  canvases.addCallback(report);
  return () => canvases.removeCallback(report);
}

/** Goes on with the trace of the worker. */
export function traced(headers: IncomingHttpHeaders, work: () => Promise<void>): Promise<void> {
  const parent = propagation.extract(context.active(), headers);
  return tracer.startActiveSpan("render", { kind: SpanKind.SERVER }, parent, async (span) => {
    try {
      await work();
    } finally {
      span.end();
    }
  });
}
