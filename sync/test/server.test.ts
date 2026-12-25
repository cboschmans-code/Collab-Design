import { HocuspocusProvider } from "@hocuspocus/provider";
import { afterAll, beforeAll, expect, test } from "vitest";
import { loadConfig } from "../src/config.js";
import { createServer } from "../src/server.js";

const server = createServer(loadConfig({ PORT: "0" }));
const url = (path: string) => `http://127.0.0.1:${server.address.port}${path}`;

beforeAll(() => server.listen());
afterAll(() => server.destroy());

test("answers health checks", async () => {
  expect((await fetch(url("/healthz"))).status).toBe(200);
  expect((await fetch(url("/readyz"))).status).toBe(200);
  expect((await fetch(url("/"))).status).toBe(404);
});

test("refuses every connection until authentication exists", async () => {
  const outcome = await new Promise((resolve) => {
    const provider = new HocuspocusProvider({
      url: url("/ws/canvas").replace("http", "ws"),
      name: "document",
      token: "anything",
      onSynced: () => finish("synced"),
      onAuthenticationFailed: () => finish("refused"),
    });
    const finish = (result: string) => {
      provider.destroy();
      resolve(result);
    };
  });

  expect(outcome).toBe("refused");
});

test("rejects invalid configuration", () => {
  expect(() => loadConfig({ PORT: "abc" })).toThrow(/PORT/);
});
