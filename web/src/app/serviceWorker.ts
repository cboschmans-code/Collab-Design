import { create } from "zustand";

const CHECK_MS = 60 * 60_000;

/** The new version that waits, if there is one. */
export const useWaitingVersion = create<{ worker: ServiceWorker | null }>(() => ({ worker: null }));

/** Keeps the app installed, and notices new versions. Not in development: there is no worker. */
export async function startServiceWorker() {
  if (!import.meta.env.PROD || !("serviceWorker" in navigator)) return;
  try {
    const registration = await navigator.serviceWorker.register("/sw.js");
    const look = () => {
      // Without a controller this is the first version, and there is nothing to replace.
      if (registration.waiting && navigator.serviceWorker.controller) {
        useWaitingVersion.setState({ worker: registration.waiting });
      }
    };
    look();
    registration.addEventListener("updatefound", () => {
      registration.installing?.addEventListener("statechange", look);
    });
    setInterval(() => void registration.update().catch(() => undefined), CHECK_MS);
  } catch (error) {
    console.warn("The app cannot be installed", error); // it works without
  }
}

export function switchVersion(worker: ServiceWorker) {
  navigator.serviceWorker.addEventListener("controllerchange", () => window.location.reload(), {
    once: true,
  });
  worker.postMessage("SKIP_WAITING");
}
