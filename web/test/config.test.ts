import { afterEach, expect, test, vi } from "vitest";
import { loadConfig } from "@/app/config";

afterEach(() => vi.unstubAllGlobals());

const serve = (body: unknown, status = 200) =>
  vi.stubGlobal("fetch", () => Promise.resolve(Response.json(body, { status })));

test("reads config.json", async () => {
  serve({ apiBaseUrl: "/" });
  await expect(loadConfig()).resolves.toEqual({ apiBaseUrl: "/" });
});

test("fails on a missing or invalid file", async () => {
  serve({}, 404);
  await expect(loadConfig()).rejects.toThrow("404");
  serve({});
  await expect(loadConfig()).rejects.toThrow("apiBaseUrl");
});
