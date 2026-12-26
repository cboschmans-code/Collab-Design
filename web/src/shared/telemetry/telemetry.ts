import { describeError, type ErrorReport } from "./describeError";
import { screenOf } from "./screenOf";

/** The collector makes a histogram of each name, so keep the set of names and outcomes small. */
export interface Measurement {
  name: "page load" | "long task" | "chat send" | "chat offline" | "canvas open" | "canvas offline";
  /** How long it took, until now. */
  ms: number;
  outcome?: string;
}

/** What the SDK does for us. It is loaded apart, so that the first screen does not wait for it. */
export interface Reporter {
  request(request: Request, send: (request: Request) => Promise<Response>): Promise<Response>;
  measured(it: Measurement & { endedAt: number; screen: string }): void;
  failed(it: ErrorReport & { at: number; screen: string }): void;
}

export interface TelemetryOptions {
  /** Where the collector listens, such as /otel. Without it nothing is kept or sent. */
  endpoint: string | undefined;
  userId: () => string | undefined;
}

const MAX_EARLY = 50;
/** Something that goes wrong all the time does not need a report each time. */
const MAX_ERRORS = 20;
/** Shorter ones are normal, such as while a canvas opens. */
const LONG_TASK_MS = 200;
const MAX_LONG_TASKS = 50;

let reporter: Reporter | null = null;
/** What happened before the reporter was there. Null when there will be none. */
let early: ((to: Reporter) => void)[] | null = [];
const reported = new Set<string>();

function report(what: (to: Reporter) => void) {
  if (reporter) what(reporter);
  else if (early && early.length < MAX_EARLY) early.push(what);
}

export async function startTelemetry(options: TelemetryOptions): Promise<void> {
  const { endpoint, userId } = options;
  if (!endpoint) {
    early = null;
    return;
  }
  window.addEventListener("error", ({ error }) => reportError(error));
  window.addEventListener("unhandledrejection", ({ reason }) => reportError(reason));
  watchLongTasks();
  try {
    const { createReporter } = await import("./reporter");
    reporter = createReporter(new URL(endpoint, window.location.origin).href, userId);
    for (const it of early ?? []) it(reporter);
  } catch {
    // Everything works without it.
  }
  early = null;
}

/** Something that has just ended. */
export function measure(measurement: Measurement) {
  const now = { endedAt: Date.now(), screen: screenOf(window.location.pathname) };
  report((it) => it.measured({ ...measurement, ...now }));
}

export function reportError(error: unknown) {
  const description = describeError(error);
  const key = `${description.type} ${description.stack}`;
  if (reported.has(key) || reported.size >= MAX_ERRORS) return;
  reported.add(key);
  const now = { at: Date.now(), screen: screenOf(window.location.pathname) };
  report((it) => it.failed({ ...description, ...now }));
}

/** Sends a request of the API, in a trace that goes on in the server. */
export function traced(
  request: Request,
  send: (request: Request) => Promise<Response>,
): Promise<Response> {
  return reporter ? reporter.request(request, send) : send(request);
}

function watchLongTasks() {
  let left = MAX_LONG_TASKS;
  try {
    new PerformanceObserver((list) => {
      for (const { duration } of list.getEntries()) {
        if (duration >= LONG_TASK_MS && left-- > 0) measure({ name: "long task", ms: duration });
      }
    }).observe({ type: "longtask" });
  } catch {
    // Not every browser can tell.
  }
}
