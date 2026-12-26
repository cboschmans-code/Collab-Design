import type { AccessToken, SignedInUser } from "@collab/api-client";
import { createStore } from "zustand/vanilla";

interface Session {
  token: string;
  /** By the clock of this computer, which may differ from the server's. */
  expiresAt: number;
  user: SignedInUser;
}

type TabMessage = { type: "token"; session: Session } | { type: "signed-out" };

/** `expired`: sign in again. `signed-out`: the user chose to leave, so do not bring them back. */
export type SessionEnd = "expired" | "signed-out";

/** There is no session any more: the user has to sign in. */
export class SignedOutError extends Error {}

const REFRESH_BEFORE_MS = 60_000;
const RETRY_MS = 5_000;
const LOCK = "collab-auth";

/**
 * Who is signed in. The access token lives in memory only; the refresh token is a cookie that
 * scripts cannot read. The tabs of a browser share that cookie, so they take turns and pass each
 * other the new token.
 */
export class AuthSession {
  readonly store = createStore<{ session: Session | null }>(() => ({ session: null }));

  readonly #baseUrl: string;
  readonly #onSignedOut: (why: SessionEnd) => void;
  readonly #tabs = new BroadcastChannel("collab-auth");
  #refreshing: Promise<string> | null = null;
  #timer: ReturnType<typeof setTimeout> | undefined;

  constructor(options: { baseUrl: string; onSignedOut: (why: SessionEnd) => void }) {
    this.#baseUrl = options.baseUrl.replace(/\/$/, "");
    this.#onSignedOut = options.onSignedOut;
    this.#tabs.onmessage = (event: MessageEvent<TabMessage>) => {
      if (event.data.type === "token") this.#accept(event.data.session);
      else this.#end("signed-out");
    };
    document.addEventListener("visibilitychange", this.#wake);
  }

  /** A token that works for a while. Fetches one when needed. */
  async token(): Promise<string> {
    const session = this.store.getState().session;
    return session && session.expiresAt - Date.now() > 10_000 ? session.token : this.refresh();
  }

  /**
   * @param refused the token that the server refused; one that another tab got since is fine
   */
  refresh(refused = this.store.getState().session?.token): Promise<string> {
    this.#refreshing ??= this.#withLock(() => this.#refresh(refused)).finally(() => {
      this.#refreshing = null;
    });
    return this.#refreshing;
  }

  /** Ends the session on the server, and returns where to go to leave Keycloak too. */
  async signOut(): Promise<string> {
    const response = await this.#post("/api/v1/auth/logout");
    if (!response.ok) throw new Error(`logout: HTTP ${response.status}`);
    const { endSessionUrl } = (await response.json()) as { endSessionUrl: string | null };
    clearTimeout(this.#timer);
    this.#tabs.postMessage({ type: "signed-out" } satisfies TabMessage);
    return endSessionUrl ?? "/";
  }

  close() {
    clearTimeout(this.#timer);
    this.#tabs.close();
    document.removeEventListener("visibilitychange", this.#wake);
  }

  /** Not every context has locks (plain http on another host). The server tolerates a race. */
  async #withLock(work: () => Promise<string>): Promise<string> {
    return "locks" in navigator ? navigator.locks.request(LOCK, work) : work();
  }

  async #refresh(refused: string | undefined): Promise<string> {
    const current = this.store.getState().session;
    if (current && current.token !== refused && current.expiresAt > Date.now()) {
      return current.token; // another tab was first
    }
    const response = await this.#post("/api/v1/auth/refresh");
    if (response.status === 401 || response.status === 403) {
      this.#end("expired");
      throw new SignedOutError();
    }
    if (!response.ok) throw new Error(`refresh: HTTP ${response.status}`);
    const body = (await response.json()) as AccessToken;
    const serverTime = Date.parse(response.headers.get("Date") ?? "") || Date.now();
    const session: Session = {
      token: body.accessToken,
      expiresAt: Date.now() + Date.parse(body.expiresAt) - serverTime,
      user: body.user,
    };
    this.#accept(session);
    this.#tabs.postMessage({ type: "token", session } satisfies TabMessage);
    return session.token;
  }

  #post(path: string): Promise<Response> {
    return fetch(this.#baseUrl + path, {
      method: "POST",
      credentials: "include",
      headers: { "X-Requested-With": "collab" },
    });
  }

  #accept(session: Session) {
    const before = this.store.getState().session;
    if (before && before.user.id !== session.user.id) {
      // Someone else signed in from another tab. Nothing on this page is theirs.
      window.location.reload();
      return;
    }
    this.store.setState({ session });
    this.#schedule(Math.max(session.expiresAt - Date.now() - REFRESH_BEFORE_MS, RETRY_MS));
  }

  #schedule(delay: number) {
    clearTimeout(this.#timer);
    this.#timer = setTimeout(() => {
      this.refresh().catch((error: unknown) => {
        if (!(error instanceof SignedOutError)) this.#schedule(RETRY_MS);
      });
    }, delay);
  }

  /** Timers stand still while a laptop sleeps. */
  readonly #wake = () => {
    const session = this.store.getState().session;
    if (
      document.visibilityState === "visible" &&
      session &&
      session.expiresAt - Date.now() < REFRESH_BEFORE_MS
    ) {
      this.#schedule(0);
    }
  };

  #end(why: SessionEnd) {
    clearTimeout(this.#timer);
    this.#onSignedOut(why);
  }
}
