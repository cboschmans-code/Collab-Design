import type { Notification } from "@collab/api-client";
import { QueryClient } from "@tanstack/react-query";
import { afterEach, expect, test, vi } from "vitest";
import { isOnScreen } from "@/features/notifications/live";
import { disablePush, enablePush, pushState, renewPush } from "@/features/notifications/push";
import { addNotification, notificationsKeys, withRead } from "@/features/notifications/queries";
import { createApiClients } from "@collab/api-client";
import { isAppPath, readPush } from "../src/sw/push";
import { id } from "./chat/samples";

const notification = (number: number, readAt: string | null = null): Notification => ({
  id: id(number),
  workspaceId: id(1),
  kind: "DM",
  title: "Grace",
  body: "hi",
  link: "/w/acme/c/1",
  readAt,
  createdAt: "2026-12-26T10:00:00Z",
});
const pages = (...items: Notification[][]) => ({
  pages: items.map((it) => ({ items: it, unreadCount: 5, nextCursor: null })),
  pageParams: items.map(() => undefined),
});

test("puts a new notification on top, once", () => {
  const client = new QueryClient();
  addNotification(client, notification(1)); // nothing is loaded yet: the first request has it
  expect(client.getQueryData(notificationsKeys.list)).toBeUndefined();
  client.setQueryData(notificationsKeys.list, pages([notification(2)], [notification(3)]));
  addNotification(client, notification(4));
  addNotification(client, notification(4));
  addNotification(client, notification(3));
  const data = client.getQueryData<ReturnType<typeof pages>>(notificationsKeys.list);
  expect(data?.pages.map((page) => page.items.map((it) => it.id))).toEqual([
    [id(4), id(2)],
    [id(3)],
  ]);
  expect(data?.pages[0]?.unreadCount).toBe(6);
});

test("counts down what is read, also when older ones are not loaded", () => {
  const before = pages([notification(1), notification(2, "earlier")], [notification(3)]);
  const some = withRead(before, [id(1), id(2)], "now");
  expect(some?.pages[0]?.unreadCount).toBe(4);
  expect(some?.pages[0]?.items.map((it) => it.readAt)).toEqual(["now", "earlier"]);
  const all = withRead(before, null, "now");
  expect(all?.pages.map((it) => it.unreadCount)).toEqual([0, 0]);
  expect(all?.pages[1]?.items[0]?.readAt).toBe("now");
});

test("knows whether the user is looking at it already", () => {
  const at = (path: string) => {
    const url = new URL(path, "http://x");
    return { pathname: url.pathname, search: url.search };
  };
  expect(isOnScreen("/w/a/c/1?m=9", at("/w/a/c/1"))).toBe(true);
  expect(isOnScreen("/w/a/c/1?m=9", at("/w/a/c/2"))).toBe(false);
  expect(isOnScreen("/w/a/c/1?m=9", at("/w/a/c/1?m=3"))).toBe(false); // somewhere in the past
  expect(isOnScreen("/w/a/c/1?thread=5&m=9", at("/w/a/c/1"))).toBe(false);
  expect(isOnScreen("/w/a/c/1?thread=5&m=9", at("/w/a/c/1?thread=5"))).toBe(true);
  expect(isOnScreen("/w/a/canvas/1?comment=5", at("/w/a/canvas/1?page=2"))).toBe(false);
  expect(isOnScreen("/w/a/canvas/1?comment=5", at("/w/a/canvas/1?comment=5"))).toBe(true);
});

test("a push never leads out of the app, and always has something to show", () => {
  for (const it of ["https://evil.example", "//evil.example", "/\\evil.example", "", null, "w/a"]) {
    expect(isAppPath(it), String(it)).toBe(false);
  }
  expect(readPush('{"title":"Grace","body":"","link":"/w/a"}')).toEqual({
    title: "Grace",
    body: "",
    link: "/w/a",
  });
  for (const it of [undefined, "", "nonsense", "null", '{"title":1,"link":"//evil.example"}']) {
    expect(readPush(it)).toEqual({ title: "Something new in Collab", body: "", link: "/" });
  }
});

// Push, with a browser that says what the test wants

afterEach(() => {
  Reflect.deleteProperty(navigator, "serviceWorker");
});

function browser(permission: NotificationPermission, answer = permission) {
  let current: object | null = null;
  const requests: string[] = [];
  const subscription = {
    endpoint: "https://push.example/1",
    toJSON: () => ({ keys: { p256dh: "p", auth: "a" } }),
    unsubscribe: vi.fn(() => {
      current = null;
      return Promise.resolve(true);
    }),
  };
  const pushManager = {
    getSubscription: () => Promise.resolve(current),
    subscribe: vi.fn(() => Promise.resolve((current = subscription))),
  };
  vi.stubGlobal("PushManager", Object);
  const Notifications = {
    permission,
    requestPermission: vi.fn(() => {
      Notifications.permission = answer;
      return Promise.resolve(answer);
    }),
  };
  vi.stubGlobal("Notification", Notifications);
  Object.defineProperty(navigator, "serviceWorker", {
    configurable: true,
    value: { getRegistration: () => Promise.resolve({ pushManager }) },
  });
  let failing = false;
  const api = createApiClients({
    baseUrl: "http://localhost",
    fetch: (request) => {
      const { pathname, search } = new URL(request.url);
      requests.push(`${request.method} ${pathname.split("/").at(-1)}${search}`);
      if (request.method === "GET") return Promise.resolve(Response.json({ publicKey: "BKey" }));
      return Promise.resolve(new Response(null, { status: failing ? 500 : 204 }));
    },
  });
  return { api, requests, pushManager, subscription, fail: () => (failing = true) };
}

test("turns pushes on and off for this browser", async () => {
  const it = browser("default", "granted");
  expect(await pushState()).toBe("off");
  await renewPush(it.api);
  expect(it.requests).toEqual([]);
  expect(await enablePush(it.api)).toBe("on");
  expect(it.pushManager.subscribe).toHaveBeenCalledWith({
    userVisibleOnly: true,
    applicationServerKey: "BKey",
  });
  expect(await pushState()).toBe("on");
  await renewPush(it.api);
  await disablePush(it.api);
  expect(await pushState()).toBe("off");
  expect(it.requests).toEqual([
    "GET vapid-public-key",
    "POST push-subscriptions",
    "POST push-subscriptions",
    `DELETE push-subscriptions?endpoint=${encodeURIComponent("https://push.example/1")}`,
  ]);
});

test("stays off when the user or the server says no", async () => {
  const refused = browser("default", "denied");
  expect(await enablePush(refused.api)).toBe("blocked");
  expect(refused.requests).toEqual([]);
  const broken = browser("granted");
  broken.fail();
  await expect(enablePush(broken.api)).rejects.toThrow();
  expect(broken.subscription.unsubscribe).toHaveBeenCalled();
  expect(await pushState()).toBe("off");
});

test("says so when the browser cannot do it", async () => {
  expect(await pushState()).toBe("unsupported");
});
