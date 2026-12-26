import { matchRoutes } from "react-router";
import { expect, test } from "vitest";
import { routes } from "@/app/routes";

// Notification links from the worker point to these, and so do links that people share.
test.each([
  ["/", "/"],
  ["/w/acme", undefined],
  ["/w/acme/c/42?thread=1&m=2", "c/:channelId"],
  ["/w/acme/canvas/42", "canvas/:documentId"],
  ["/w/acme/admin/members", "admin/*"],
  ["/settings/notifications", "/settings/*"],
  ["/nope", "*"],
])("%s has a screen", (path, route) => {
  const last = matchRoutes(routes, path)?.at(-1)?.route;
  expect(last?.path).toBe(route);
  expect(last?.element ?? last?.lazy).toBeDefined();
});
