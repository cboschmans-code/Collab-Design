const PATIENCE_MS = 10_000;

/**
 * Reloads with the newest version of the app. A plain reload is not enough: the service worker keeps
 * serving the version it knows until a newer one may take over.
 */
export async function reloadNewestVersion(): Promise<void> {
  try {
    if ("serviceWorker" in navigator) await takeOver(navigator.serviceWorker);
  } catch {
    // Offline, or blocked. Reloading is the best that is left.
  }
  window.location.reload();
}

async function takeOver(container: ServiceWorkerContainer) {
  const registration = await container.getRegistration();
  if (!registration) return;
  await registration.update();
  const { installing } = registration;
  const patience = AbortSignal.timeout(PATIENCE_MS);
  if (installing) {
    await until(installing, "statechange", patience, () => installing.state !== "installing");
  }
  if (!registration.waiting) return;
  const changed = until(container, "controllerchange", patience, () => true);
  registration.waiting.postMessage("SKIP_WAITING");
  await changed;
}

function until(target: EventTarget, event: string, patience: AbortSignal, done: () => boolean) {
  return new Promise<void>((resolve) => {
    target.addEventListener(event, () => done() && resolve(), { signal: patience });
    patience.addEventListener("abort", () => resolve(), { once: true });
  });
}
