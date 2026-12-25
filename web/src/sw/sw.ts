import { cleanupOutdatedCaches, precacheAndRoute, type PrecacheEntry } from "workbox-precaching";

declare const self: ServiceWorkerGlobalScope & { __WB_MANIFEST: (PrecacheEntry | string)[] };

// Only the app shell and hashed assets. API and WebSocket traffic is never cached.
cleanupOutdatedCaches();
precacheAndRoute(self.__WB_MANIFEST);
