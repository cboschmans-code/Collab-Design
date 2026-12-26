import { cleanupOutdatedCaches, precacheAndRoute, type PrecacheEntry } from "workbox-precaching";
import { isAppPath, type OpenLink, readPush } from "./push";

declare const self: ServiceWorkerGlobalScope & { __WB_MANIFEST: (PrecacheEntry | string)[] };

// Only the app shell and hashed assets. API and WebSocket traffic is never cached.
cleanupOutdatedCaches();
precacheAndRoute(self.__WB_MANIFEST);

// A new version waits until the user agrees to reload.
self.addEventListener("message", (event) => {
  if (event.data === "SKIP_WAITING") void self.skipWaiting();
});

self.addEventListener("push", (event) => {
  const { title, body, link } = readPush(event.data?.text());
  // A tag replaces an earlier one about the same thing.
  event.waitUntil(
    self.registration.showNotification(title, {
      body,
      icon: "/icon.svg",
      tag: link,
      data: { link },
    }),
  );
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  const { link } = event.notification.data as { link: string };
  event.waitUntil(isAppPath(link) ? open(link) : Promise.resolve());
});

/** In a tab that is open already, or else in a new one. */
async function open(link: string) {
  const tabs = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
  const tab = tabs.find((it) => it.focused) ?? tabs[0];
  if (!tab) {
    await self.clients.openWindow(link);
    return;
  }
  await tab.focus();
  tab.postMessage({ type: "open-link", link } satisfies OpenLink);
}
