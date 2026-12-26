import { readFileSync } from "node:fs";
import { Ajv2020 } from "ajv/dist/2020.js";
import { expect, test } from "vitest";
import * as Y from "yjs";
import { buildProjection, type CanvasProjection, canvasRoots } from "../src/index.js";

const schemaFile = new URL("../../../contracts/canvas-projection/v1.json", import.meta.url);
const validate = new Ajv2020().compile(JSON.parse(readFileSync(schemaFile, "utf8")));

// The example from the canvas sync doc.
const example: CanvasProjection = {
  documentId: "doc",
  schemaVersion: 1,
  pages: [
    {
      id: "p1",
      name: "Checkout",
      layers: [
        {
          id: "l1",
          type: "frame",
          name: "Checkout v2",
          parentId: null,
          bounds: [0, 0, 1440, 900],
          text: [],
        },
        {
          id: "l2",
          type: "text",
          name: "Title",
          parentId: "l1",
          bounds: [80, 64, 400, 48],
          text: ["Pay now"],
        },
        {
          id: "l3",
          type: "image",
          name: "Logo",
          parentId: "l1",
          bounds: [80, 0, 120, 40],
          assetId: "a1",
        },
      ],
    },
  ],
};

test("the projection types match the contract schema", () => {
  expect(validate(example), JSON.stringify(validate.errors)).toBe(true);
});

test("the schema rejects an unknown version", () => {
  expect(validate({ ...example, schemaVersion: 2 })).toBe(false);
});

function node(values: Record<string, unknown>): Y.Map<unknown> {
  const base = { pageId: "p1", type: "rect", name: "", x: 0, y: 0, width: 1, height: 1, z: "a" };
  return new Y.Map(Object.entries({ parentId: null, ...base, ...values }));
}

function canvas(nodes: Record<string, unknown>): Y.Doc {
  const doc = new Y.Doc();
  const roots = canvasRoots(doc);
  roots.pageOrder.push(["p2", "p1", "p1", "gone"]);
  roots.pages.set("p1", new Y.Map([["name", "First"]]));
  roots.pages.set("p2", new Y.Map([["name", "Second"]]));
  for (const [id, it] of Object.entries(nodes)) roots.nodes.set(id, it as Y.Map<unknown>);
  return doc;
}

const layersOf = (doc: Y.Doc) => {
  const { projection, skipped } = buildProjection(doc, "doc");
  expect(validate(projection), JSON.stringify(validate.errors)).toBe(true);
  return { layers: projection.pages[1]?.layers ?? [], pages: projection.pages, skipped };
};

test("projects every type of node", () => {
  const { layers, pages, skipped } = layersOf(
    canvas({
      rect: node({ z: "a" }),
      ellipse: node({ type: "ellipse", z: "b" }),
      text: node({ type: "text", z: "c", name: "Title", text: new Y.Text("Pay now") }),
      image: node({ type: "image", z: "d", assetId: "a1" }),
      frame: node({ type: "frame", z: "e", x: 1.5, width: 200 }),
      connector: node({ type: "connector", z: "f" }),
    }),
  );

  expect(pages.map((it) => it.name)).toEqual(["Second", "First"]);
  expect(layers.map((it) => it.type)).toEqual("rect ellipse text image frame connector".split(" "));
  expect(layers[2]).toMatchObject({ name: "Title", text: ["Pay now"] });
  expect(layers[3]).toMatchObject({ assetId: "a1" });
  expect(layers[4]).toMatchObject({ bounds: [1.5, 0, 200, 1] });
  expect(skipped).toBe(0);
});

test("lists a frame before what is in it, and siblings by their index", () => {
  const { layers } = layersOf(
    canvas({
      front: node({ z: "a2" }),
      inner: node({ parentId: "frame", z: "Zz" }),
      frame: node({ type: "frame", z: "a1" }),
      deeper: node({ parentId: "frame", z: "a0" }),
    }),
  );

  expect(layers.map((it) => it.id)).toEqual(["frame", "inner", "deeper", "front"]);
});

test("survives nodes that make no sense", () => {
  const { layers, skipped } = layersOf(
    canvas({
      good: node({}),
      orphan: node({ parentId: "gone", name: 7, z: null }),
      type: node({ type: "video" }),
      number: node({ x: NaN }),
      page: node({ pageId: "gone" }),
      map: "not a map",
    }),
  );

  expect(layers.map((it) => [it.id, it.parentId, it.name])).toEqual([
    ["orphan", null, ""],
    ["good", null, ""],
  ]);
  expect(skipped).toBe(4);
});

test("keeps frames that were moved into each other", () => {
  const { layers } = layersOf(
    canvas({
      a: node({ type: "frame", parentId: "b", z: "a1" }),
      b: node({ type: "frame", parentId: "a", z: "a2" }),
      self: node({ type: "frame", parentId: "self", z: "a3" }),
    }),
  );

  expect(layers.map((it) => [it.id, it.parentId])).toEqual([
    ["a", null],
    ["b", "a"],
    ["self", null],
  ]);
});
