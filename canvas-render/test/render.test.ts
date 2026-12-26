import { createNode, FIRST_PAGE, updateNodes, updatePage } from "@collab/canvas-model";
import { writeFile } from "node:fs/promises";
import { afterAll, beforeAll, describe, expect, test } from "vitest";
import * as Y from "yjs";
import { canvas, startStorage } from "./samples.js";
import { Eyes, graphicsProcesses, startService } from "./service.js";

const RED = "#ff0000";
const GREEN = "#00ff00";
const BLUE = "#0000ff";
const PAGE = "#f8fafc";
const MISSING = "#e2e8f0";
/** Around what is drawn: the margin, and half of a line of 0. */
const MARGIN = 20;

let storage: Awaited<ReturnType<typeof startStorage>>;
let service: Awaited<ReturnType<typeof startService>>;
let eyes: Eyes;
let photo: Buffer;
let failures = 0;

beforeAll(async () => {
  storage = await startStorage((path, response) => {
    if (path === "/hangs") return;
    if (path === "/fails") failures++;
    const status = { "/gone": 404, "/fails": 500 }[path] ?? 200;
    response.writeHead(status).end(path === "/broken" ? "not a picture" : photo);
  });
  [service, eyes] = await Promise.all([
    startService({ S3_ENDPOINT: storage.url, RENDER_TIMEOUT_MS: "20000" }),
    Eyes.open(),
  ]);
  photo = await png({ snapshot: canvas((add) => add({ style: fill(BLUE) })).snapshot });
});

afterAll(async () => {
  storage.close();
  await Promise.all([service.close(), eyes.close()]);
});

const fill = (colour: string) => ({ fill: colour, strokeWidth: 0 });

async function png(body: object): Promise<Buffer> {
  const response = await service.render(body);
  expect(response.status, await response.clone().text()).toBe(200);
  expect(response.headers.get("content-type")).toBe("image/png");
  return Buffer.from(await response.arrayBuffer());
}

const refused = async (body: object) => {
  const response = await service.render(body);
  return [response.status, ((await response.json()) as { code: string }).code];
};

describe("a picture of a page", () => {
  test("has everything on it at its scale, on the colour of the page", async () => {
    const { snapshot, doc } = canvas((add) => {
      add({ x: -50, y: 10, width: 100, height: 60, style: fill(RED) });
      add({ x: 150, y: 10, width: 100, height: 60, type: "ellipse", style: fill(GREEN) });
    });
    const places = { left: [30, 30], right: [250, 50], between: [170, 50] } as const;
    const see = async (body: object, by = 1) =>
      eyes.see(
        await png(body),
        Object.fromEntries(Object.entries(places).map(([k, [x, y]]) => [k, [x * by, y * by]])),
      );
    const colours = { left: RED, right: GREEN, between: PAGE };
    expect(await see({ snapshot })).toEqual({ width: 340, height: 100, colours });
    expect(await see({ snapshot, scale: 2 }, 2)).toEqual({ width: 680, height: 200, colours });

    updatePage(doc, FIRST_PAGE, { background: "#112233" });
    const dark = Buffer.from(Y.encodeStateAsUpdate(doc)).toString("base64");
    expect((await see({ snapshot: dark })).colours).toEqual({ ...colours, between: "#112233" });
  });

  test("leaves out what is hidden, and what a frame cuts off", async () => {
    const { snapshot, doc } = canvas(() => undefined);
    const place = { pageId: FIRST_PAGE, parentId: null, x: 0, y: 0, width: 100, height: 100 };
    const frame = createNode(doc, { type: "frame", ...place, style: fill(RED) });
    const big = { width: 1000, x: 50, y: 50, height: 10, parentId: frame };
    createNode(doc, { type: "rect", ...place, ...big, style: fill(GREEN) });
    const far = createNode(doc, { type: "rect", ...place, x: 5000, style: fill(BLUE) });
    updateNodes(doc, new Map([[far, { visible: false }]]));
    const after = Buffer.from(Y.encodeStateAsUpdate(doc)).toString("base64");
    expect(after).not.toBe(snapshot);
    expect(
      await eyes.see(await png({ snapshot: after }), {
        frame: [MARGIN + 10, MARGIN + 10],
        inside: [MARGIN + 90, MARGIN + 55],
        cut: [MARGIN + 105, MARGIN + 55],
      }),
    ).toEqual({
      width: 100 + 2 * MARGIN,
      height: 100 + 2 * MARGIN,
      colours: { frame: RED, inside: GREEN, cut: PAGE },
    });
  });

  test("is of the first page, or of the one that was asked for", async () => {
    const { snapshot, second } = canvas((add, page) => {
      add({ style: fill(RED) });
      add({ pageId: page, style: fill(BLUE) });
    });
    const middle = { middle: [70, 70] as [number, number] };
    expect((await eyes.see(await png({ snapshot }), middle)).colours).toEqual({ middle: RED });
    expect((await eyes.see(await png({ snapshot, pageId: second }), middle)).colours).toEqual({
      middle: BLUE,
    });
    expect(await refused({ snapshot, pageId: "none" })).toEqual([422, "PAGE_NOT_FOUND"]);
  });

  test("fits in a frame, in the middle", async () => {
    const { snapshot } = canvas((add) => {
      add({ width: 4000, height: 100, style: fill(RED) });
    });
    const seen = await eyes.see(await png({ snapshot, frame: { width: 1000, height: 600 } }), {
      middle: [500, 300],
      start: [60, 300],
      side: [40, 300],
      above: [500, 280],
    });
    const colours = { middle: RED, start: RED, side: PAGE, above: PAGE };
    expect(seen).toEqual({ width: 1000, height: 600, colours });
    // Something small does not fill it.
    const small = canvas((add) => add({ width: 10, height: 10, style: fill(RED) })).snapshot;
    expect(
      (
        await eyes.see(await png({ snapshot: small, frame: { width: 1000, height: 600 } }), {
          in: [515, 315],
          out: [530, 330],
        })
      ).colours,
    ).toEqual({ in: RED, out: PAGE });
  });

  test("exists of an empty page", async () => {
    const { snapshot } = canvas(() => undefined);
    const { width, height, colours } = await eyes.see(await png({ snapshot }), { a: [9, 9] });
    expect([width, height, colours["a"]]).toEqual([840, 640, PAGE]);
  });

  test("has no seams where the parts of a large one meet", async () => {
    const { snapshot } = canvas((add) => {
      add({ width: 3000, height: 2500, style: fill(RED) });
    });
    const seen = await eyes.see(
      await png({ snapshot }),
      Object.fromEntries([2046, 2047, 2048, 2049].map((it) => [it, [it, it]])),
    );
    expect(seen.width).toBe(3040);
    expect(new Set(Object.values(seen.colours))).toEqual(new Set([RED]));
  });

  test("is made smaller when it would not fit in memory", async () => {
    const { snapshot } = canvas((add) => {
      add({ x: -900_000, style: fill(RED) });
      add({ x: 900_000, style: fill(RED) });
    });
    const { width, height } = await eyes.see(await png({ snapshot, scale: 4 }));
    expect(width).toBe(16_384);
    expect(height).toBeGreaterThan(0);
  });
});

test("text, lines and arrows are drawn", async () => {
  const { snapshot, doc } = canvas(() => undefined);
  const place = { pageId: FIRST_PAGE, parentId: null };
  const box = { ...place, width: 160, height: 80, style: { fill: "#fde68a", stroke: "#b45309" } };
  const from = createNode(doc, { ...box, type: "rect", x: 0, y: 0 });
  const to = createNode(doc, { ...box, type: "ellipse", x: 320, y: 120 });
  createNode(doc, {
    ...place,
    type: "connector",
    x: 0,
    y: 0,
    width: 0,
    height: 0,
    from: { nodeId: from, anchor: "right" },
    to: { nodeId: to, anchor: "left" },
    style: { stroke: "#1d4ed8", strokeWidth: 3 },
  } as Parameters<typeof createNode>[1]);
  createNode(doc, {
    ...place,
    type: "text",
    x: 0,
    y: 140,
    width: 260,
    height: 60,
    text: "Élan, 你好, 🙂 and a line that wraps",
    fontSize: 24,
    style: { fill: "#000000" },
  } as Parameters<typeof createNode>[1]);
  const state = Buffer.from(Y.encodeStateAsUpdate(doc)).toString("base64");
  expect(state).not.toBe(snapshot);
  const picture = await png({ snapshot: state, scale: 2 });
  if (process.env["KEEP"]) await writeFile(process.env["KEEP"], picture);
  // The dark pixels of the text, wherever its font puts them.
  const row = Object.fromEntries(
    Array.from({ length: 400 }, (_, i) => [i, [44 + i, 2 * (MARGIN + 140) + 34]]),
  ) as Record<string, [number, number]>;
  const ink = Object.values((await eyes.see(picture, row)).colours).filter((it) => it < "#400000");
  expect(ink.length).toBeGreaterThan(20);
  const line = await eyes.see(picture, { line: [2 * (MARGIN + 180), 2 * (MARGIN + 40) + 1] });
  expect(line.colours).toEqual({ line: "#1d4ed8" });
});

// The width of an H, in thousandths of the size of the font, and the empty space beside it.
test.each([
  ["Sans", 741, 98],
  ["Mono", 600, 69],
])("text is in our own font: %s", async (fontFamily, width, space) => {
  const { snapshot } = canvas((add) => {
    const text = "HHHHHHHHHH";
    const node = { type: "text", text, fontFamily, fontSize: 100, width: 900, height: 140 };
    add({ ...node, style: { fill: "#000000" } } as never);
  });
  const row = Object.fromEntries(
    Array.from({ length: 900 }, (_, x) => [String(x), [MARGIN + x, MARGIN + 85]]),
  ) as Record<string, [number, number]>;
  const { width: end, colours } = await eyes.see(await png({ snapshot }), row);
  const ink = Object.keys(colours).filter(
    (x) => MARGIN + Number(x) < end && (colours[x] ?? "") < "#808080",
  );
  // A font of the computer is more than 10 off.
  expect(Math.abs(Number(ink[0]) - space / 10)).toBeLessThan(4);
  expect(Math.abs(Number(ink.at(-1)) - width + space / 10)).toBeLessThan(4);
});

// This is 200.6 wide. With letters of whole pixels it is 200, and then it would fit.
test("lines break where they do in an editor", async () => {
  const { snapshot } = canvas((add) => {
    const text = "again and again. Ελληνικά,";
    const node = { type: "text", text, fontFamily: "Sans", fontSize: 16, lineHeight: 1.4 };
    add({ ...node, width: 200, height: 45, style: { fill: "#000000" } } as never);
  });
  const secondLine = Object.fromEntries(
    Array.from({ length: 60 }, (_, x) => [String(x), [MARGIN + x, MARGIN + 34]]),
  ) as Record<string, [number, number]>;
  const { colours } = await eyes.see(await png({ snapshot }), secondLine);
  expect(Object.values(colours).some((it) => it < "#808080")).toBe(true);
});

describe("pictures in a canvas", () => {
  const withPicture = (assetId = "a") =>
    canvas((add) => add({ type: "image", assetId, fit: "fill", style: {} } as never)).snapshot;
  const middle = { middle: [70, 70] as [number, number] };
  const colourWith = async (path: string) =>
    (
      await eyes.see(
        await png({ snapshot: withPicture(), assetUrls: { a: storage.url + path } }),
        middle,
      )
    ).colours["middle"];

  test("come from storage", async () => {
    expect(await colourWith("/photo")).toBe(BLUE);
  });

  test("are grey when they are gone, damaged or not ours to see", async () => {
    expect(await colourWith("/gone")).toBe(MISSING);
    expect(await colourWith("/broken")).toBe(MISSING);
    const seen = await eyes.see(await png({ snapshot: withPicture("../../secret") }), middle);
    expect(seen.colours).toEqual({ middle: MISSING });
  });

  test("have to be there, or it is tried again later", async () => {
    const assetUrls = { a: `${storage.url}/fails` };
    const answer = await refused({ snapshot: withPicture(), assetUrls });
    expect(answer).toEqual([502, "PICTURE_UNAVAILABLE"]);
    expect(failures).toBe(1);
  });

  test("never come from anywhere else", async () => {
    const assetUrls = { a: "http://169.254.169.254/latest" };
    const answer = await refused({ snapshot: withPicture(), assetUrls });
    expect(answer).toEqual([400, "INVALID_REQUEST"]);
  });
});

test("a PDF has one page, as large as the canvas", async () => {
  const { snapshot } = canvas((add) => add({ width: 260, height: 60, style: fill(RED) }));
  for (const scale of [1, 3]) {
    const response = await service.render({ snapshot, format: "pdf", scale });
    expect(response.headers.get("content-type")).toBe("application/pdf");
    const text = Buffer.from(await response.arrayBuffer()).toString("latin1");
    expect(text.startsWith("%PDF-")).toBe(true);
    expect(text.match(/\/Type\s*\/Page\b/g)).toHaveLength(1);
    // 300 by 100 pixels of 1/96 inch, in points of 1/72.
    const [, width, height] = /\/MediaBox\s*\[0 0 ([\d.]+) ([\d.]+)\]/.exec(text) ?? [];
    expect(Number(width)).toBeCloseTo(225, 0);
    expect(Number(height)).toBeCloseTo(75, 0);
  }
});

test("says what is wrong with a request", async () => {
  const { snapshot } = canvas(() => undefined);
  expect(await refused({ snapshot: "not base64!" })).toEqual([400, "INVALID_REQUEST"]);
  expect(await refused({ snapshot, scale: 5 })).toEqual([400, "INVALID_REQUEST"]);
  expect(await refused({ snapshot, format: "svg" })).toEqual([400, "INVALID_REQUEST"]);
  const nonsense = Buffer.from("this is no document").toString("base64");
  expect(await refused({ snapshot: nonsense })).toEqual([422, "UNREADABLE_SNAPSHOT"]);
});

describe("under pressure", () => {
  const hanging = () => ({
    snapshot: canvas((add) => add({ type: "image", assetId: "a", fit: "fill" } as never)).snapshot,
    assetUrls: { a: `${storage.url}/hangs` },
  });
  const simple = canvas((add) => add({ style: fill(RED) })).snapshot;

  test("stops after a while, and takes the next", async () => {
    const env = { RENDER_PAGES: "1", RENDER_QUEUE: "1", RENDER_TIMEOUT_MS: "3000" };
    const small = await startService({ S3_ENDPOINT: storage.url, ...env });
    try {
      const codes = await Promise.all(
        [hanging(), { snapshot: simple }, { snapshot: simple }].map(async (body, i) => {
          await new Promise((resolve) => setTimeout(resolve, i * 200));
          return (await small.render(body)).status;
        }),
      );
      expect(codes).toEqual([504, 200, 503]);
      expect((await fetch(`${small.url}/readyz`)).status).toBe(200);
    } finally {
      await small.close();
    }
  });

  test("does nothing for who has left", async () => {
    const env = { RENDER_PAGES: "1", RENDER_QUEUE: "5", RENDER_TIMEOUT_MS: "20000" };
    const small = await startService({ S3_ENDPOINT: storage.url, ...env });
    try {
      const leaving = small.render(hanging(), AbortSignal.timeout(1_000)).catch(() => "left");
      const started = performance.now();
      expect(await leaving).toBe("left");
      expect((await small.render({ snapshot: simple })).status).toBe(200);
      expect(performance.now() - started).toBeLessThan(10_000);
    } finally {
      await small.close();
    }
  });

  // The kernel does this when memory runs out. The browser then draws nothing, without an error.
  test("never answers with a picture that has parts missing", async () => {
    const reached = Promise.withResolvers<undefined>();
    const release = Promise.withResolvers<undefined>();
    const slow = await startStorage((_, response) => {
      reached.resolve(undefined);
      void release.promise.then(() => response.writeHead(404).end());
    });
    const others = graphicsProcesses();
    const small = await startService({ S3_ENDPOINT: slow.url });
    try {
      const answer = small.render({ ...hanging(), assetUrls: { a: `${slow.url}/a` } });
      await reached.promise;
      const ours = graphicsProcesses().filter((it) => !others.includes(it));
      expect(ours).toHaveLength(1);
      for (const it of ours) process.kill(it, "SIGKILL");
      release.resolve(undefined);
      expect((await answer).status).toBe(500);
      expect((await small.render({ snapshot: simple })).status).toBe(200);
    } finally {
      await small.close();
      slow.close();
    }
  });

  test("refuses a body that is too large", async () => {
    const small = await startService({ S3_ENDPOINT: storage.url, MAX_REQUEST_BYTES: "1000" });
    try {
      const response = await small.render({ snapshot: "A".repeat(4_000) });
      expect(response.status).toBe(413);
    } finally {
      await small.close();
    }
  });
});
