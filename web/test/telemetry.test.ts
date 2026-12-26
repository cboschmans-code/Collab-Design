import { once } from "node:events";
import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { text } from "node:stream/consumers";
import { afterAll, beforeAll, beforeEach, expect, test, vi } from "vitest";
import { ApiError } from "@/shared/api";
import { describeError } from "@/shared/telemetry/describeError";
import { screenOf } from "@/shared/telemetry/screenOf";

const CHANNEL = "0199f0c2-7f6e-7c3a-9b1d-2f4a5b6c7d8e";

/** What the collector got, per path. Under Vitest the SDK sends with Node, not with fetch. */
let received: Record<string, string>;
const answer = new Response("{}");
const collector = createServer((request, response) => {
  void text(request).then((body) => {
    const path = request.url ?? "";
    received[path] = (received[path] ?? "") + body;
    response.writeHead(200, { "Content-Type": "application/json" }).end("{}");
  });
});
const options = { endpoint: "", userId: () => "ada" };

beforeAll(async () => {
  collector.listen(0, "127.0.0.1");
  await once(collector, "listening");
  options.endpoint = `http://127.0.0.1:${(collector.address() as AddressInfo).port}/otel`;
});
afterAll(() => collector.close().closeAllConnections());
beforeEach(() => {
  vi.resetModules();
  received = {};
});

const load = () => import("@/shared/telemetry");
const TRACES = "/otel/v1/traces";
const LOGS = "/otel/v1/logs";
const eventually = { timeout: 10_000 };

test("sends measurements, also those from before it started", async () => {
  const { measure, startTelemetry } = await load();
  measure({ name: "page load", ms: 1_200 });
  await startTelemetry(options);
  measure({ name: "chat send", ms: 30, outcome: "TIMEOUT" });
  await expect.poll(() => received[TRACES] ?? "", eventually).toContain("chat send");
  expect(received[TRACES]).toContain("page load");
  expect(received[TRACES]).toContain("TIMEOUT");
  expect(received[TRACES]).toContain("collab-web");
}, 15_000);

test("sends an error once, without what it says", async () => {
  const { reportError, startTelemetry } = await load();
  await startTelemetry(options);
  const error = new SyntaxError(`"see you at 5" is not valid JSON`);
  reportError(error);
  reportError(error);
  await expect.poll(() => received[LOGS] ?? "", eventually).toContain("SyntaxError");
  expect(received[LOGS]).toContain("telemetry.test.ts");
  expect(received[LOGS]).toContain("ada");
  expect(received[LOGS]).not.toContain("see you");
  expect(received[LOGS]?.split("exception.type")).toHaveLength(2);
}, 15_000);

test("passes the trace of a request on, without its address", async () => {
  const { startTelemetry, traced } = await load();
  await startTelemetry(options);
  const seen: string[] = [];
  const ask = () => {
    const url = `http://localhost/api/v1/channels/${CHANNEL}/messages?q=secret`;
    return traced(new Request(url), (it) => {
      seen.push(it.headers.get("traceparent") ?? "");
      return Promise.resolve(answer);
    });
  };
  for (let it = 0; it < 200; it++) expect(await ask()).toBe(answer);
  expect(seen.every((it) => /^00-[0-9a-f]{32}-[0-9a-f]{16}-0[01]$/.test(it))).toBe(true);
  // About one in ten. This goes wrong once in millions of times.
  const kept = seen.filter((it) => it.endsWith("01")).length;
  expect(kept).toBeGreaterThan(1);
  expect(kept).toBeLessThan(60);
  await expect
    .poll(() => received[TRACES] ?? "", eventually)
    .toContain("/api/v1/channels/:id/messages");
  expect(received[TRACES]).not.toContain("secret");
  expect(received[TRACES]).not.toContain(CHANNEL);
}, 15_000);

test("does nothing without a collector", async () => {
  const { measure, reportError, startTelemetry, traced } = await load();
  await startTelemetry({ ...options, endpoint: undefined });
  measure({ name: "chat send", ms: 30 });
  reportError(new Error("x"));
  const request = new Request("http://localhost/api/v1/me");
  expect(await traced(request, () => Promise.resolve(answer))).toBe(answer);
  expect(request.headers.has("traceparent")).toBe(false);
  expect(received).toEqual({});
});

test("names a screen without names and ids", () => {
  expect(screenOf(`/w/acme/c/${CHANNEL}`)).toBe("/w/:slug/c/:id");
  expect(screenOf("/settings/profile")).toBe("/settings/profile");
  expect(screenOf("/")).toBe("/");
});

test("describes an error by its kind and place", () => {
  const stack = [
    "Error: at home",
    "at least: hello",
    "    at send (http://localhost/assets/index-a1.js:3:14)",
    "send@http://localhost/assets/index-a1.js:3:14",
  ].join("\n");
  const error = Object.assign(new Error("at home"), { stack });
  expect(describeError(error)).toEqual({
    type: "Error",
    code: undefined,
    stack:
      "at send (http://localhost/assets/index-a1.js:3:14)\nsend@http://localhost/assets/index-a1.js:3:14",
  });
  expect(describeError(new ApiError(409, { code: "SLUG_TAKEN" })).code).toBe("409 SLUG_TAKEN");
  expect(describeError("text of a message")).toEqual({
    type: "string",
    code: undefined,
    stack: "",
  });
});
