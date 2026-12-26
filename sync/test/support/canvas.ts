import { exportJWK, generateKeyPair, SignJWT } from "jose";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import { createServer, type IncomingMessage } from "node:http";
import type { AddressInfo } from "node:net";
import { buffer } from "node:stream/consumers";
import * as Y from "yjs";

export const PUBLIC_URL = "https://collab.example";
const ISSUER = `${PUBLIC_URL}/api/v1/auth`;

interface Stored {
  workspaceId: string;
  version: number;
  state: Buffer;
  projection: { pages: { layers: unknown[] }[] } | null;
  meta: { baseVersion: number; editorIds: string[]; yjsVersion: string; streamId: string } | null;
  versionsByStreamId: Map<string, number>;
  access: Map<string, "EDIT" | "VIEW">;
  collaborationEnabled: boolean;
  deleted: boolean;
}

/** Stands in for the app: the internal API of Canvas, and the keys and service tokens of Auth. */
export class FakeCanvas {
  readonly documents = new Map<string, Stored>();
  readonly requests: string[] = [];
  /** Everything that was asked and answered, for the contract test. */
  readonly exchanges: Exchange[] = [];
  readonly traces = new Set<string>();
  /** Answers everything with a 503. */
  down = false;
  url = "";
  private readonly server = createServer((request, response) => {
    const { traceparent } = request.headers;
    if (typeof traceparent === "string") this.traces.add(traceparent.split("-")[1] ?? "");
    this.answer(request).then(
      ({ status, body = "", headers = {} }) => response.writeHead(status, headers).end(body),
      (error: unknown) => response.writeHead(500).end(String(error)),
    );
  });

  private constructor(private readonly keys: Awaited<ReturnType<typeof generateKeyPair>>) {}

  static async start(): Promise<FakeCanvas> {
    const canvas = new FakeCanvas(await generateKeyPair("ES256"));
    canvas.server.listen(0, "127.0.0.1");
    await once(canvas.server, "listening");
    canvas.url = `http://127.0.0.1:${(canvas.server.address() as AddressInfo).port}`;
    return canvas;
  }

  stop() {
    this.server.close();
    this.server.closeAllConnections();
  }

  add(
    access: Record<string, "EDIT" | "VIEW"> = {},
    workspaceId: string = randomUUID(),
    id: string = randomUUID(),
  ): string {
    this.documents.set(id, {
      workspaceId,
      version: 0,
      state: Buffer.alloc(0),
      projection: null,
      meta: null,
      versionsByStreamId: new Map(),
      access: new Map(Object.entries(access)),
      collaborationEnabled: true,
      deleted: false,
    });
    return id;
  }

  get(id: string): Stored {
    const document = this.documents.get(id);
    if (!document) throw new Error(`No document ${id}`);
    return document;
  }

  /** The stored content. */
  contentOf(id: string): Y.Doc {
    const document = new Y.Doc();
    const { state } = this.get(id);
    if (state.length > 0) Y.applyUpdate(document, state);
    return document;
  }

  tokenFor(
    userId: string,
    { name = "Ada", seconds = 600, issuer = ISSUER }: Partial<TokenOptions> = {},
  ): Promise<string> {
    return new SignJWT({ name })
      .setProtectedHeader({ alg: "ES256", kid: "test" })
      .setSubject(userId)
      .setIssuer(issuer)
      .setAudience("collab")
      .setExpirationTime(Math.floor(Date.now() / 1_000) + seconds)
      .sign(this.keys.privateKey);
  }

  private async answer(request: IncomingMessage): Promise<Answer> {
    const { method = "", url = "" } = request;
    const body = await buffer(request);
    this.requests.push(`${method} ${url}`);
    const answer = await this.decide(request, url, body);
    const contentType = request.headers["content-type"] ?? null;
    this.exchanges.push({ method, path: url, contentType, body, answer });
    return answer;
  }

  private async decide(request: IncomingMessage, url: string, body: Buffer): Promise<Answer> {
    if (this.down) return { status: 503 };
    if (url === "/jwks") {
      const key = { ...(await exportJWK(this.keys.publicKey)), kid: "test", alg: "ES256" };
      return json(200, { keys: [key] });
    }
    if (url === "/token") {
      const basic = `Basic ${Buffer.from("canvas-sync:secret").toString("base64")}`;
      if (request.headers.authorization !== basic) return { status: 401 };
      if (body.toString() !== "grant_type=client_credentials") return { status: 400 };
      return json(200, { access_token: "service", token_type: "Bearer", expires_in: 300 });
    }
    if (request.headers.authorization !== "Bearer service") return { status: 401 };
    const [id = "", action] = url.replace("/internal/canvas/documents/", "").split("/");
    if (id === "access-batch") {
      const it = JSON.parse(body.toString()) as { documentId: string; userIds: string[] };
      const levels = it.userIds.map((user) => [user, this.levelOf(it.documentId, user)]);
      return json(200, Object.fromEntries(levels));
    }
    const document = this.documents.get(id);
    if (action === "access") {
      const { userId } = JSON.parse(body.toString()) as { userId: string };
      return json(200, {
        access: this.levelOf(id, userId),
        workspaceId: document?.workspaceId ?? null,
        collaborationEnabled: document?.collaborationEnabled ?? false,
        deleted: document?.deleted ?? false,
      });
    }
    if (!document || document.deleted) return { status: 404 };
    if (action === "state") {
      const headers = { "X-Snapshot-Version": String(document.version) };
      return { status: 200, body: document.state, headers };
    }
    return this.store(document, request, body);
  }

  private async store(document: Stored, request: IncomingMessage, body: Buffer): Promise<Answer> {
    const type = request.headers["content-type"] ?? "";
    const form = await new Response(new Uint8Array(body), {
      headers: { "content-type": type },
    }).formData();
    const [state, projection, metaPart] = ["state", "projection", "meta"].map(
      (it) => form.get(it) as File | null,
    );
    const meta = JSON.parse((await metaPart?.text()) ?? "") as NonNullable<Stored["meta"]>;
    const known = document.versionsByStreamId.get(meta.streamId);
    if (known !== undefined) return json(201, { snapshotVersion: known });
    if (meta.baseVersion !== document.version) {
      const problem = { title: "Conflict", status: 409, code: "STALE_BASE_VERSION" };
      return {
        status: 409,
        body: JSON.stringify({ ...problem, currentVersion: document.version }),
        headers: { "Content-Type": "application/problem+json" },
      };
    }
    document.version++;
    document.state = Buffer.from((await state?.arrayBuffer()) ?? new ArrayBuffer());
    document.projection = projection
      ? (JSON.parse(await projection.text()) as Stored["projection"])
      : null;
    document.meta = meta;
    document.versionsByStreamId.set(meta.streamId, document.version);
    return json(201, { snapshotVersion: document.version });
  }

  private levelOf(id: string, userId: string) {
    const document = this.documents.get(id);
    return document && !document.deleted ? (document.access.get(userId) ?? "NONE") : "NONE";
  }
}

interface TokenOptions {
  name: string;
  seconds: number;
  issuer: string;
}

export interface Exchange {
  method: string;
  path: string;
  contentType: string | null;
  body: Buffer;
  answer: Answer;
}

interface Answer {
  status: number;
  body?: string | Buffer;
  headers?: Record<string, string>;
}

const json = (status: number, content: unknown): Answer => ({
  status,
  body: JSON.stringify(content),
  headers: { "Content-Type": "application/json" },
});
