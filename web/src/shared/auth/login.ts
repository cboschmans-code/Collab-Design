const KEY = "collab.login-started";
const LOOP_MS = 10_000;

/**
 * Leaves for the sign-in page, and comes back to where the user is now. Returns false when we
 * only just came from there: then signing in does not work, and trying again would go on forever.
 */
export function goToLogin(): boolean {
  const last = Number(sessionStorage.getItem(KEY));
  if (Date.now() - last < LOOP_MS) return false;
  sessionStorage.setItem(KEY, String(Date.now()));
  window.location.assign(loginUrl(window.location));
  return true;
}

export function loginUrl({ pathname, search }: Pick<Location, "pathname" | "search">): string {
  return `/api/v1/auth/login?returnTo=${encodeURIComponent(pathname + search)}`;
}

/** Signing in worked, so the next time may follow at once. */
export function loginSucceeded() {
  sessionStorage.removeItem(KEY);
}
