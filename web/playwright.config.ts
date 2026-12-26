import { defineConfig } from "@playwright/test";

/** Needs the local stack: `docker compose up -d --build`. */
export default defineConfig({
  testDir: "e2e",
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: true,
  workers: 3,
  reporter: "list",
  outputDir: "build/e2e",
  use: {
    baseURL: process.env["COLLAB_URL"] ?? "http://localhost:8000",
    trace: "retain-on-failure",
    channel: "chromium", // the default headless one has no notifications
  },
});
