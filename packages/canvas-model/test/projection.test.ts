import { readFileSync } from "node:fs";
import { Ajv2020 } from "ajv/dist/2020.js";
import { expect, test } from "vitest";
import type { CanvasProjection } from "../src/index.js";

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
