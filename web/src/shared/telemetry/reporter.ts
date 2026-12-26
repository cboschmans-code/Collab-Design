import {
  type Attributes,
  SeverityNumber,
  SpanKind,
  SpanStatusCode,
  TraceFlags,
} from "@opentelemetry/api";
import { OTLPLogExporter } from "@opentelemetry/exporter-logs-otlp-http";
import { OTLPTraceExporter } from "@opentelemetry/exporter-trace-otlp-http";
import { resourceFromAttributes } from "@opentelemetry/resources";
import { BatchLogRecordProcessor, LoggerProvider } from "@opentelemetry/sdk-logs";
import {
  BatchSpanProcessor,
  type Sampler,
  SamplingDecision,
  TraceIdRatioBasedSampler,
  TracerProvider,
} from "@opentelemetry/sdk-trace";
import { screenOf } from "./screenOf";
import type { Reporter } from "./telemetry";

/** As in the app, which goes on with a trace only if we keep it. */
const SAMPLED_REQUESTS = 0.1;
/** Marks the spans that the collector makes metrics of. */
const MEASUREMENT = "collab.measurement";

const some = new TraceIdRatioBasedSampler(SAMPLED_REQUESTS);
/** All measurements, because the metrics have to count every one, and some of the requests. */
const sampler: Sampler = {
  shouldSample: (context, traceId, _name, _kind, attributes) =>
    attributes[MEASUREMENT]
      ? { decision: SamplingDecision.RECORD_AND_SAMPLED }
      : some.shouldSample(context, traceId),
  toString: () => "measurements and some requests",
};

/**
 * There are no metrics here: with those, every tab would be a series of its own in Prometheus. The
 * instrumentations of OpenTelemetry are not here either: they send whole addresses, in which there
 * can be a search text, or a signature that gives access to a file.
 */
export function createReporter(endpoint: string, userId: () => string | undefined): Reporter {
  const resource = resourceFromAttributes({
    "service.name": "collab-web",
    "service.version": __RELEASE__,
  });
  const traces = new OTLPTraceExporter({ url: `${endpoint}/v1/traces` });
  const logs = new OTLPLogExporter({ url: `${endpoint}/v1/logs` });
  const tracer = new TracerProvider({
    resource,
    sampler,
    spanProcessors: [new BatchSpanProcessor({ exporter: traces })],
  }).getTracer("collab-web");
  const logger = new LoggerProvider({
    resource,
    processors: [new BatchLogRecordProcessor({ exporter: logs })],
  }).getLogger("collab-web");

  return {
    async request(request, send) {
      const route = screenOf(new URL(request.url).pathname);
      const span = tracer.startSpan(`${request.method} ${route}`, {
        kind: SpanKind.CLIENT,
        root: true,
        attributes: { "http.request.method": request.method, "url.template": route },
      });
      const { traceId, spanId, traceFlags } = span.spanContext();
      const flags = traceFlags & TraceFlags.SAMPLED ? "01" : "00";
      request.headers.set("traceparent", `00-${traceId}-${spanId}-${flags}`);
      try {
        const response = await send(request);
        span.setAttribute("http.response.status_code", response.status);
        if (response.status >= 500) span.setStatus({ code: SpanStatusCode.ERROR });
        return response;
      } catch (error) {
        span.setStatus({ code: SpanStatusCode.ERROR });
        throw error;
      } finally {
        span.end();
      }
    },
    measured({ name, ms, outcome = "ok", screen, endedAt }) {
      const attributes: Attributes = { [MEASUREMENT]: true, outcome, "collab.screen": screen };
      tracer.startSpan(name, { root: true, startTime: endedAt - ms, attributes }).end(endedAt);
    },
    failed({ type, code, stack, screen, at }) {
      const user = userId();
      logger.emit({
        timestamp: at,
        severityNumber: SeverityNumber.ERROR,
        severityText: "ERROR",
        body: "error in the browser",
        attributes: {
          "exception.type": type,
          "exception.stacktrace": stack,
          "collab.screen": screen,
          "user_agent.original": navigator.userAgent,
          ...(code && { "collab.code": code }),
          ...(user && { "user.id": user }),
        },
      });
    },
  };
}
