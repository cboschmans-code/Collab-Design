import { type AnyValue, diag, logs, SeverityNumber, trace } from "@opentelemetry/api";
import { PrometheusExporter } from "@opentelemetry/exporter-prometheus";
import { type NodeSDKConfiguration, startNodeSdk } from "@opentelemetry/sdk-node";
import type { RequestListener } from "node:http";
import { multistream, type Logger, pino } from "pino";

export interface TelemetryOptions {
  /** What this service is called in the telemetry. */
  name: string;
  /** Whether everything goes to the collector. */
  isExporting: boolean;
  logLevel: "trace" | "debug" | "info" | "warn" | "error";
  /** Libraries that make spans. Mind what they put in there, such as whole addresses. */
  instrumentations?: NodeSDKConfiguration["instrumentations"];
}

export interface Telemetry {
  log: Logger;
  /** Answers /metrics. Null when everything goes to the collector. */
  metrics: RequestListener | null;
  /** Sends what is left. */
  stop(): Promise<void>;
}

/**
 * Sends traces, metrics and logs to the collector, or only shows the metrics on /metrics. Start it
 * before anything that makes metrics: those that exist already go nowhere. The SDK reads the standard OTEL_ variables by itself.
 */
export function startTelemetry(options: TelemetryOptions): Telemetry {
  const { name, isExporting, logLevel, instrumentations = [] } = options;
  const prometheus = isExporting ? null : new PrometheusExporter({ preventServerStart: true });
  const log = createLog(name, logLevel, isExporting);
  const sdk = startNodeSdk({
    // Its own messages, such as that the collector is away.
    logLevel: "none",
    resourceAttributes: { "service.name": name },
    // What the pod is called comes from the chart, in OTEL_RESOURCE_ATTRIBUTES.
    resourceDetectors: [],
    instrumentations,
    ...(prometheus && { metricReaders: [prometheus], spanProcessors: [], logRecordProcessors: [] }),
  });
  const complain = (message: string) => log.warn({ message }, "telemetry");
  diag.setLogger(
    {
      error: complain,
      warn: complain,
      info: () => undefined,
      debug: () => undefined,
      verbose: () => undefined,
    },
    { suppressOverrideMessage: true },
  );
  return {
    log,
    metrics:
      prometheus && ((request, response) => prometheus.getMetricsRequestHandler(request, response)),
    stop: () => sdk.shutdown().catch(() => undefined),
  };
}

function createLog(
  name: string,
  level: TelemetryOptions["logLevel"],
  isExporting: boolean,
): Logger {
  const options = {
    level,
    mixin() {
      const { traceId, spanId } = trace.getActiveSpan()?.spanContext() ?? {};
      return traceId ? { traceId, spanId } : {};
    },
  };
  if (!isExporting) return pino(options);
  const streams = [
    { level, stream: process.stdout },
    { level, stream: { write: (line: string) => sendLine(name, line) } },
  ];
  return pino(options, multistream(streams));
}

const SEVERITIES: Record<number, [SeverityNumber, string]> = {
  10: [SeverityNumber.TRACE, "TRACE"],
  20: [SeverityNumber.DEBUG, "DEBUG"],
  30: [SeverityNumber.INFO, "INFO"],
  40: [SeverityNumber.WARN, "WARN"],
  50: [SeverityNumber.ERROR, "ERROR"],
  60: [SeverityNumber.FATAL, "FATAL"],
};

/** What the record has a place of its own for, or the SDK adds. */
const ELSEWHERE = new Set(["level", "time", "msg", "pid", "hostname", "traceId", "spanId"]);

/** Runs while the line is logged, so the record gets the trace that is active then. */
function sendLine(name: string, line: string): void {
  const entry = JSON.parse(line) as Record<string, AnyValue>;
  const [severityNumber, severityText] = SEVERITIES[Number(entry["level"])] ?? [];
  logs.getLogger(name).emit({
    timestamp: Number(entry["time"]),
    severityNumber: severityNumber ?? SeverityNumber.UNSPECIFIED,
    severityText: severityText ?? "",
    body: entry["msg"] ?? "",
    attributes: Object.fromEntries(Object.entries(entry).filter(([key]) => !ELSEWHERE.has(key))),
  });
}
