import {
  buildProjection,
  createNode,
  ensurePage,
  FIRST_PAGE,
  initDocument,
} from "@collab/canvas-model";
import { Ajv, type ValidateFunction } from "ajv";
import addFormats from "ajv-formats";
import { readFile, writeFile } from "node:fs/promises";
import { afterAll, beforeAll, describe, expect, test } from "vitest";
import { parse } from "yaml";
import * as Y from "yjs";
import { HttpCanvasApi } from "../src/adapters/canvasApi.js";
import { DocumentGone } from "../src/application/ports.js";
import { type Exchange, FakeCanvas } from "./support/canvas.js";

/**
 * The requests that sync really sends, and what it expects back. The app gets the same requests in
 * its own tests (CanvasFlowTests). After a change: UPDATE_RECORDINGS=1 pnpm --filter
 * @collab/sync exec vitest run contract
 */
const RECORDING = new URL("../../contracts/recordings/canvas-internal.json", import.meta.url);
const SPECS = new URL("../../contracts/openapi/", import.meta.url);

// The app's test puts its own in their place, which have to be as long.
const IDS = {
  document: "11111111-1111-4111-8111-111111111111",
  unknownDocument: "22222222-2222-4222-8222-222222222222",
  editor: "33333333-3333-4333-8333-333333333333",
  viewer: "44444444-4444-4444-8444-444444444444",
  stranger: "55555555-5555-4555-8555-555555555555",
};

interface Recorded {
  method: string;
  path: string;
  contentType: string | null;
  /** Base64, because a part of it is a Yjs state. */
  body: string;
  status: number;
}

let canvas: FakeCanvas;
let recorded: Recorded[];
let exchanges: Exchange[];

beforeAll(async () => {
  canvas = await FakeCanvas.start();
  await everythingSyncAsks();
  exchanges = canvas.exchanges.filter((it) => it.path.startsWith("/internal/"));
  recorded = exchanges.map(({ method, path, contentType, body, answer }) => ({
    method,
    path,
    contentType,
    body: body.toString("base64"),
    status: answer.status,
  }));
  if (process.env["UPDATE_RECORDINGS"]) {
    await writeFile(RECORDING, `${JSON.stringify(recorded, null, 2)}\n`);
  }
});
afterAll(() => canvas.stop());

async function everythingSyncAsks() {
  canvas.add({ [IDS.editor]: "EDIT", [IDS.viewer]: "VIEW" }, undefined, IDS.document);
  const api = new HttpCanvasApi(
    {
      url: canvas.url,
      tokenUrl: `${canvas.url}/token`,
      clientId: "canvas-sync",
      clientSecret: "secret",
      timeoutMs: 3_000,
    },
    { info: () => undefined, warn: () => undefined, error: () => undefined },
  );
  expect(await api.resolveAccess(IDS.document, IDS.editor)).toMatchObject({ access: "EDIT" });
  expect(await api.resolveAccess(IDS.unknownDocument, IDS.editor)).toMatchObject({
    access: "NONE",
    workspaceId: null,
  });
  const users = [IDS.editor, IDS.viewer, IDS.stranger];
  expect([...(await api.resolveAccessOfUsers(IDS.document, users)).values()]).toEqual([
    "EDIT",
    "VIEW",
    "NONE",
  ]);
  expect(await api.loadState(IDS.document)).toMatchObject({ snapshotVersion: 0 });

  const doc = new Y.Doc();
  initDocument(doc);
  ensurePage(doc);
  const place = { pageId: FIRST_PAGE, parentId: null, x: 0, y: 0, width: 200, height: 40 };
  createNode(doc, { type: "text", ...place, text: "Pay now" } as Parameters<typeof createNode>[1]);
  const snapshot = {
    state: Y.encodeStateAsUpdate(doc),
    projection: JSON.stringify(buildProjection(doc, IDS.document).projection),
    baseVersion: 0,
    editorIds: [IDS.editor],
    yjsVersion: "13.6.33",
    streamId: "1700000000000-0",
  };
  expect(await api.storeSnapshot(IDS.document, snapshot)).toBe(1);
  // Again, such as after a timeout.
  expect(await api.storeSnapshot(IDS.document, snapshot)).toBe(1);
  // As a pod that has missed version 1.
  const late = { ...snapshot, streamId: "1700000000001-0" };
  expect(await api.storeSnapshot(IDS.document, late)).toBe("conflict");
  const without = { ...late, baseVersion: 1, projection: null };
  expect(await api.storeSnapshot(IDS.document, without)).toBe(2);
  expect(await api.loadState(IDS.document)).toMatchObject({ snapshotVersion: 2 });
  await expect(api.loadState(IDS.unknownDocument)).rejects.toThrow(DocumentGone);
}

describe("the internal API of Canvas", () => {
  test("gets the same requests as the app is tested with", async () => {
    const before = JSON.parse(await readFile(RECORDING, "utf8")) as Recorded[];
    expect(await Promise.all(recorded.map(shapeOf))).toEqual(
      await Promise.all(before.map(shapeOf)),
    );
  });

  test("is asked and answered as the contract says", async () => {
    const contract = await Contract.read();
    for (const it of exchanges) await contract.check(it);
  });
});

/** Everything but the content, which has random ids in it. */
async function shapeOf({ method, path, contentType, body, status }: Recorded) {
  const content = Buffer.from(body, "base64");
  const shape = { method, path, status, contentType: contentType?.split(";")[0] ?? null };
  if (shape.contentType === "application/json") {
    return { ...shape, body: JSON.parse(content.toString()) as unknown };
  }
  if (shape.contentType !== "multipart/form-data") return { ...shape, body: content.length };
  const parts = await partsOf(contentType, content);
  return {
    ...shape,
    parts: [...parts].map(([name, it]) => [name, it.type, it.name]),
    meta: JSON.parse((await parts.get("meta")?.text()) ?? "null") as unknown,
  };
}

async function partsOf(contentType: string | null, body: Buffer) {
  const headers = { "content-type": contentType ?? "" };
  const form = await new Response(new Uint8Array(body), { headers }).formData();
  return new Map([...form].map(([name, value]) => [name, value as File]));
}

type Node = Record<string, unknown>;

/** Checks against contracts/openapi, with the references between its files. */
class Contract {
  private readonly ajv = new Ajv({ strict: false, allErrors: true });
  private readonly checks = new Map<string, ValidateFunction>();

  private constructor(private readonly specs: Map<string, Node>) {
    addFormats.default(this.ajv);
    for (const it of ["binary", "int64"]) this.ajv.addFormat(it, true);
    for (const [name, spec] of specs) this.ajv.addSchema(spec, `file:///${name}`);
  }

  static async read(): Promise<Contract> {
    const names = ["canvas-internal.yaml", "common.yaml"];
    const texts = await Promise.all(names.map((it) => readFile(new URL(it, SPECS), "utf8")));
    return new Contract(new Map(names.map((it, i) => [it, parse(texts[i] ?? "") as Node])));
  }

  async check({ method, path, contentType, body, answer }: Exchange) {
    const what = `${method} ${path} ${answer.status}`;
    const template = path.replace(/[0-9a-f-]{36}/, "{id}");
    const operation = `canvas-internal.yaml#/paths/${escaped(template)}/${method.toLowerCase()}`;
    if (contentType) {
      const [type = ""] = contentType.split(";");
      const content = type.startsWith("multipart/")
        ? await readParts(await partsOf(contentType, body))
        : (JSON.parse(body.toString()) as unknown);
      this.validate(what, `${operation}/requestBody/content/${escaped(type)}/schema`, content);
    }
    const [, place] = this.find(`${operation}/responses/${answer.status}`, what);
    const type = answer.headers?.["Content-Type"];
    if (type) {
      const content = JSON.parse(String(answer.body)) as unknown;
      this.validate(what, `${place}/content/${escaped(type)}/schema`, content);
    }
  }

  private validate(what: string, place: string, content: unknown) {
    this.find(place, what);
    let check = this.checks.get(place);
    if (!check) {
      check = this.ajv.compile({ $ref: `file:///${place}` });
      this.checks.set(place, check);
    }
    expect(check(content), `${what}: ${this.ajv.errorsText(check.errors)}`).toBe(true);
  }

  /** What is at a place, and its real place when that only refers to another. */
  private find(place: string, what: string): [Node, string] {
    const [file = "", pointer = ""] = place.split("#");
    let node: unknown = this.specs.get(file);
    for (const key of pointer.split("/").slice(1)) {
      const name = decodeURIComponent(key).replaceAll("~1", "/").replaceAll("~0", "~");
      node = (node as Node | undefined)?.[name];
    }
    if (typeof node !== "object" || node === null) {
      throw new Error(`${what} is not in the contract: ${place}`);
    }
    const { $ref } = node as { $ref?: string };
    if (!$ref || place.endsWith("/schema")) return [node as Node, place];
    return this.find($ref.startsWith("#") ? file + $ref : $ref.replace("./", ""), what);
  }
}

const escaped = (key: string) =>
  encodeURIComponent(key.replaceAll("~", "~0").replaceAll("/", "~1"));

async function readParts(parts: Map<string, File>) {
  const read = [...parts].map(async ([name, it]) => {
    const isMeta = name === "meta";
    return [name, isMeta ? (JSON.parse(await it.text()) as unknown) : await it.text()] as const;
  });
  return Object.fromEntries(await Promise.all(read));
}
