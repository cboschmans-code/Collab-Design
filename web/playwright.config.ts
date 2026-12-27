import { defineConfig } from "@playwright/test";

/** Needs the local stack: `docker compose up -d --build`. */
export default defineConfig({
  testDir: "e2e",
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: true,
  workers: 3,
  // On GitHub, failures also show on the page of the run, which needs no sign-in.
  reporter: process.env["GITHUB_ACTIONS"] ? [["list"], ["github"]] : "list",
  outputDir: "build/e2e",
  use: {
    baseURL: process.env["COLLAB_URL"] ?? "http://localhost:8000",
    trace: "retain-on-failure",
    channel: "chromium", // the default headless one has no notifications
  },
});
