import { once } from "node:events";
import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { buffer } from "node:stream/consumers";
import { Redis } from "ioredis";
import { afterEach, beforeEach, expect, inject, test, vi } from "vitest";
import { Metrics } from "./support/metrics.js";
import { World } from "./support/world.js";

let world: World;
beforeEach(async () => {
  world = await World.start();
});
afterEach(() => world.end());

const eventually = { timeout: 10_000, interval: 50 };

const metric = async (pod: { port: number }, name: string, ...labels: string[]) =>
  (await Metrics.of(pod)).value(name, ...labels);

test("counts what happens, for /metrics", async () => {
  const pod = await world.process();
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  const grace = await world.open(pod, id, "VIEW");
  await expect.poll(() => ada.isSynced() && grace.isSynced(), eventually).toBe(true);
  expect(await metric(pod, "sync_connections", 'access="edit"')).toBe(1);
  expect(await metric(pod, "sync_connections", 'access="view"')).toBe(1);
  expect(await metric(pod, "sync_documents_loaded")).toBe(1);

  world.canvas.down = true;
  ada.draw();
  grace.mark("not allowed");
  await expect
    .poll(() => metric(pod, "sync_oldest_unsnapshotted_seconds"), eventually)
    .toBeGreaterThan(0.2);
  await expect.poll(() => metric(pod, "sync_snapshot_failures_total"), eventually).toBe(1);
  world.canvas.down = false;
  await expect.poll(() => metric(pod, "sync_oldest_unsnapshotted_seconds"), eventually).toBe(0);
  expect(await metric(pod, "sync_updates_total")).toBe(1);
  expect(await metric(pod, "sync_readonly_drops_total")).toBe(1);
  expect(await metric(pod, "sync_update_bytes_count")).toBe(1);
  expect(await metric(pod, "sync_snapshot_seconds_count", 'outcome="ok"')).toBe(1);
  expect(await metric(pod, "sync_canvas_api_seconds_count", 'call="load"')).toBe(1);
  expect(await metric(pod, "sync_redis_seconds_count", 'op="append"')).toBe(1);

  world.canvas.get(id).access.delete(ada.userId);
  await world.tell("canvas:permissions-changed", { documentId: id, userIds: [ada.userId] });
  await expect.poll(() => metric(pod, "sync_access_revocations_total"), eventually).toBe(1);
  expect(await metric(pod, "sync_revocation_latency_seconds_count")).toBe(1);
});

test("measures the way to other pods, and leaves nothing behind", async () => {
  // A database of its own, because a rescue also takes the canvases of other tests.
  const redis = { ...inject("redis"), db: 2 };
  const options = { redis, intervals: { probeMs: 100, rescueMs: 200 } };
  const [first, second] = [await world.process(options), await world.process(options)];
  for (const pod of [first, second]) {
    await expect
      .poll(() => metric(pod, "sync_relay_latency_seconds_count"), eventually)
      .toBeGreaterThan(5);
    expect(await metric(pod, "sync_relay_probe_failures_total")).toBeNull();
  }
  const direct = new Redis(redis);
  const log = "collab:canvas:stream:00000000-0000-0000-0000-000000000000";
  await expect.poll(() => direct.xlen(log), eventually).toBeLessThan(3);
  direct.disconnect();
  // Canvas is not asked about it.
  expect(world.canvas.requests).toEqual([]);
});

test("sends traces, metrics and logs to the collector", async () => {
  const received = new Map<string, string>();
  const collector = createServer((request, response) => {
    void buffer(request).then((body) => {
      const path = request.url ?? "";
      received.set(path, (received.get(path) ?? "") + body.toString("latin1"));
      response.writeHead(200).end();
    });
  }).listen(0, "127.0.0.1");
  await once(collector, "listening");
  vi.stubEnv(
    "OTEL_EXPORTER_OTLP_ENDPOINT",
    `http://127.0.0.1:${(collector.address() as AddressInfo).port}`,
  );
  vi.stubEnv("OTEL_METRIC_EXPORT_INTERVAL", "300");
  vi.stubEnv("OTEL_METRIC_EXPORT_TIMEOUT", "300");
  vi.stubEnv("OTEL_BSP_SCHEDULE_DELAY", "100");
  vi.stubEnv("OTEL_BLRP_SCHEDULE_DELAY", "100");
  try {
    const pod = await world.process({ config: { COLLAB_OTLP_ENABLED: "true" } });
    expect((await fetch(`http://127.0.0.1:${pod.port}/metrics`)).status).toBe(404);
    const id = world.canvas.add();
    const ada = await world.open(pod, id);
    await expect.poll(() => ada.isSynced(), eventually).toBe(true);
    world.canvas.down = true;
    ada.draw();
    // The log of a snapshot that fails, in the trace of that snapshot.
    await expect.poll(() => received.get("/v1/logs"), eventually).toContain("could not save");
    await expect.poll(() => received.get("/v1/metrics"), eventually).toContain("sync.updates");
    await expect.poll(() => received.get("/v1/traces"), eventually).toContain("snapshot");
    for (const it of received.values()) expect(it).toContain("canvas-sync");
    expect(world.canvas.traces.size).toBeGreaterThan(0);
  } finally {
    vi.unstubAllEnvs();
    collector.close();
    collector.closeAllConnections();
  }
});
