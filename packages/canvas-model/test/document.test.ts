import { expect, test } from "vitest";
import * as Y from "yjs";
import { canvasRoots, initDocument, SCHEMA_VERSION } from "../src/index.js";

test("initDocument records the schema version once", () => {
  const doc = new Y.Doc();

  initDocument(doc);
  const state = Y.encodeStateVector(doc);
  initDocument(doc);

  expect(canvasRoots(doc).meta.get("schemaVersion")).toBe(SCHEMA_VERSION);
  expect(Y.encodeStateVector(doc)).toEqual(state);
});
