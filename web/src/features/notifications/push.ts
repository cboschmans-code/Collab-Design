import type { ApiClients } from "@collab/api-client";
import { unwrap } from "@/shared/api";

/**
 * `unsupported`: this browser cannot, or not in this window. `blocked`: the user refused before,
 * and only they can change that, in the settings of the browser.
 */
export type PushState = "unsupported" | "blocked" | "off" | "on";

async function registration(): Promise<ServiceWorkerRegistration | undefined> {
  if (!("serviceWorker" in navigator && "PushManager" in window && "Notification" in window)) {
    return undefined;
  }
  return navigator.serviceWorker.getRegistration();
}

async function subscription(): Promise<PushSubscription | null> {
  return (await (await registration())?.pushManager.getSubscription()) ?? null;
}

/** For this browser only. */
export async function pushState(): Promise<PushState> {
  if (!(await registration())) return "unsupported";
  if (Notification.permission === "denied") return "blocked";
  return Notification.permission === "granted" && (await subscription()) ? "on" : "off";
}

/** Asks the user for permission, so call it when they click. */
export async function enablePush(api: ApiClients): Promise<PushState> {
  const worker = await registration();
  if (!worker) return "unsupported";
  if ((await Notification.requestPermission()) !== "granted") return pushState();
  const { publicKey } = await unwrap(api.worker.GET("/api/v1/notifications/vapid-public-key"));
  // One that was made with another key would be refused.
  await (await worker.pushManager.getSubscription())?.unsubscribe();
  const created = await worker.pushManager.subscribe({
    userVisibleOnly: true,
    applicationServerKey: publicKey,
  });
  try {
    await register(api, created);
  } catch (error) {
    await created.unsubscribe();
    throw error;
  }
  return "on";
}

export async function disablePush(api: ApiClients): Promise<void> {
  const current = await subscription();
  if (!current) return;
  // First here: then nothing arrives any more, whatever the server answers.
  await current.unsubscribe();
  await unwrap(
    api.worker.DELETE("/api/v1/notifications/push-subscriptions", {
      params: { query: { endpoint: current.endpoint } },
    }),
  );
}

/**
 * On every visit. The browser may have renewed the subscription, or someone else may have used
 * this browser before: then their pushes must not come here any more.
 */
export async function renewPush(api: ApiClients): Promise<void> {
  const current = await subscription();
  if (current) await register(api, current);
}

async function register(api: ApiClients, it: PushSubscription) {
  const { p256dh = "", auth = "" } = it.toJSON().keys ?? {};
  await unwrap(
    api.worker.POST("/api/v1/notifications/push-subscriptions", {
      body: { endpoint: it.endpoint, keys: { p256dh, auth } },
    }),
  );
}
