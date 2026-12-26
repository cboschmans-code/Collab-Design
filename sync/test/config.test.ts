import { expect, test } from "vitest";
import { loadConfig } from "../src/config.js";
import { environment } from "./support/environment.js";

test("reads the addresses of all Sentinels", () => {
  const config = loadConfig({
    ...environment("http://app:8080"),
    REDIS_SENTINELS: "one:26379, two",
  });

  expect(config.REDIS_SENTINELS).toEqual([
    { host: "one", port: 26379 },
    { host: "two", port: 26379 },
  ]);
});

test("rejects invalid configuration", () => {
  expect(() => loadConfig({ ...environment("http://app:8080"), PORT: "abc" })).toThrow(/PORT/);
  expect(() => loadConfig({})).toThrow(/REDIS_SENTINELS/);
});
