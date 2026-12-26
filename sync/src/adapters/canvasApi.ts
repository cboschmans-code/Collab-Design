import CircuitBreaker from "opossum";
import { setTimeout as sleep } from "node:timers/promises";
import { z } from "zod";
import {
  type CanvasApi,
  DocumentGone,
  type Logger,
  type NewSnapshot,
  type StoredState,
  Unavailable,
} from "../application/ports.js";
import { timeCanvas } from "../metrics.js";

const RETRIES = 2;
const SNAPSHOT_TIMEOUT_MS = 10_000;
/** The most users that one call may ask about. */
const BATCH = 500;

const level = z.enum(["EDIT", "VIEW", "NONE"]);
const decision = z.object({
  access: level,
  workspaceId: z.string().nullish(),
  collaborationEnabled: z.boolean(),
  deleted: z.boolean(),
});
const stored = z.object({ snapshotVersion: z.number() });
const serviceToken = z.object({ access_token: z.string(), expires_in: z.number() });

export interface CanvasApiOptions {
  url: string;
  tokenUrl: string;
  clientId: string;
  clientSecret: string;
  timeoutMs: number;
}

interface Call {
  name: "access" | "access-batch" | "load" | "store";
  path: string;
  init?: RequestInit;
  timeoutMs?: number;
}

/** An answer that trying again does not change. */
class Refused extends Error {}

export class HttpCanvasApi implements CanvasApi {
  private token: { value: string; until: number } | null = null;
  private readonly breaker;

  constructor(
    private readonly options: CanvasApiOptions,
    logger: Logger,
  ) {
    this.breaker = new CircuitBreaker((call: Call) => this.attempt(call), {
      timeout: false,
      volumeThreshold: 10,
      errorThresholdPercentage: 50,
      resetTimeout: 10_000,
    });
    this.breaker.on("open", () => logger.error({}, "Canvas keeps failing: not calling it for now"));
    this.breaker.on("close", () => logger.info({}, "Canvas answers again"));
  }

  /** Half open counts as up: somebody has to try it. */
  isUp(): boolean {
    return !this.breaker.opened;
  }

  async resolveAccess(documentId: string, userId: string) {
    const answer = await this.json("access", `/${documentId}/access`, { userId });
    const { workspaceId, ...rest } = decision.parse(await answer.json());
    return { ...rest, workspaceId: workspaceId ?? null };
  }

  async resolveAccessOfUsers(documentId: string, userIds: string[]) {
    const found = new Map<string, z.infer<typeof level>>();
    for (let start = 0; start < userIds.length; start += BATCH) {
      const some = userIds.slice(start, start + BATCH);
      const answer = await this.json("access-batch", "/access-batch", {
        documentId,
        userIds: some,
      });
      const levels = z.record(z.string(), level).parse(await answer.json());
      for (const it of some) found.set(it, levels[it] ?? "NONE");
    }
    return found;
  }

  async loadState(documentId: string): Promise<StoredState> {
    const answer = await this.call({
      name: "load",
      path: `/${documentId}/state`,
      timeoutMs: SNAPSHOT_TIMEOUT_MS,
    });
    expect(answer, 200);
    return {
      state: new Uint8Array(await body(answer)),
      snapshotVersion: z.coerce.number().int().parse(answer.headers.get("x-snapshot-version")),
    };
  }

  async storeSnapshot(documentId: string, it: NewSnapshot): Promise<number | "conflict"> {
    const { state, projection, ...meta } = it;
    const form = new FormData();
    form.set(
      "state",
      new Blob([state as Uint8Array<ArrayBuffer>], { type: "application/octet-stream" }),
      "state",
    );
    if (projection !== null) {
      form.set("projection", new Blob([projection], { type: "application/json" }), "projection");
    }
    form.set("meta", new Blob([JSON.stringify(meta)], { type: "application/json" }));
    const answer = await this.call({
      name: "store",
      path: `/${documentId}/snapshots`,
      init: { method: "POST", body: form },
      timeoutMs: SNAPSHOT_TIMEOUT_MS,
    });
    if (answer.status === 409) {
      await answer.body?.cancel();
      return "conflict";
    }
    if (answer.status === 413) {
      // Over the soft limit it is stored all the same, and the answer has the version.
      const soft = stored.safeParse(await answer.json().catch(() => null));
      if (soft.success) return soft.data.snapshotVersion;
      throw new Refused(`Canvas does not accept a state of ${state.length} bytes`);
    }
    expect(answer, 201);
    return stored.parse(await answer.json()).snapshotVersion;
  }

  private async json(name: Call["name"], path: string, content: unknown): Promise<Response> {
    const answer = await this.call({
      name,
      path,
      init: {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(content),
      },
    });
    expect(answer, 200);
    return answer;
  }

  private async call(call: Call): Promise<Response> {
    try {
      return await timeCanvas(call.name, () => this.breaker.fire(call));
    } catch (error) {
      throw new Unavailable(`Canvas: ${String(error)}`, { cause: error });
    }
  }

  /** Every call can be repeated safely: a snapshot by its streamId. */
  private async attempt({ path, init, timeoutMs }: Call): Promise<Response> {
    let renewed = false;
    for (let failures = 0; ;) {
      try {
        const answer = await fetch(`${this.options.url}/internal/canvas/documents${path}`, {
          ...init,
          headers: { ...init?.headers, Authorization: `Bearer ${await this.serviceToken()}` },
          signal: AbortSignal.timeout(timeoutMs ?? this.options.timeoutMs),
        });
        // Its key may have been replaced.
        if (answer.status === 401 && !renewed) {
          renewed = true;
          this.token = null;
          await answer.body?.cancel();
          continue;
        }
        if (answer.status < 500 && answer.status !== 401) return answer;
        await answer.body?.cancel();
        throw new Error(`HTTP ${answer.status}`);
      } catch (error) {
        if (++failures > RETRIES) throw error;
        await sleep(100 * 2 ** failures * (0.5 + Math.random()));
      }
    }
  }

  private async serviceToken(): Promise<string> {
    if (this.token && this.token.until > Date.now()) return this.token.value;
    const { tokenUrl, clientId, clientSecret, timeoutMs } = this.options;
    const answer = await fetch(tokenUrl, {
      method: "POST",
      headers: {
        Authorization: `Basic ${Buffer.from(`${clientId}:${clientSecret}`).toString("base64")}`,
      },
      body: new URLSearchParams({ grant_type: "client_credentials" }),
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (!answer.ok) throw new Error(`No service token: HTTP ${answer.status}`);
    const { access_token, expires_in } = serviceToken.parse(await answer.json());
    this.token = { value: access_token, until: Date.now() + (expires_in - 60) * 1_000 };
    return access_token;
  }
}

function expect(answer: Response, status: number): void {
  if (answer.status === status) return;
  void answer.body?.cancel();
  if (answer.status === 404) throw new DocumentGone("Canvas does not know this document");
  throw new Refused(`Canvas answered with HTTP ${answer.status}`);
}

/** The connection can still break while the state comes in. */
async function body(answer: Response): Promise<ArrayBuffer> {
  try {
    return await answer.arrayBuffer();
  } catch (error) {
    throw new Unavailable("Canvas: the state did not arrive", { cause: error });
  }
}
