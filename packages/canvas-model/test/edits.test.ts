import { describe, expect, test } from "vitest";
import * as Y from "yjs";
import {
  addPage,
  arrange,
  buildProjection,
  canvasRoots,
  copyNodes,
  createNode,
  deleteNodes,
  deletePage,
  ensurePage,
  FIRST_PAGE,
  LOCAL_ORIGIN,
  moveNodes,
  type NewNode,
  pageMatrix,
  pasteNodes,
  readCopies,
  readNodes,
  readPages,
  replaceContent,
  setParent,
  setText,
  textChange,
  updateNodes,
} from "../src/index.js";

function newDoc() {
  const doc = new Y.Doc();
  ensurePage(doc);
  return doc;
}

const rect = (more: Partial<NewNode> = {}): NewNode => ({
  type: "rect",
  pageId: FIRST_PAGE,
  x: 0,
  y: 0,
  width: 100,
  height: 50,
  ...more,
});

const nodeOf = (doc: Y.Doc, id: string) => {
  const node = readNodes(doc).get(id);
  if (!node) throw new Error(`No node ${id}`);
  return node;
};

const order = (doc: Y.Doc) =>
  buildProjection(doc, "d").projection.pages[0]?.layers.map((it) => it.name);

/** A second person with the same document, who is offline until `meet`. */
function colleague(doc: Y.Doc) {
  const other = new Y.Doc();
  Y.applyUpdate(other, Y.encodeStateAsUpdate(doc));
  const meet = () => {
    Y.applyUpdate(other, Y.encodeStateAsUpdate(doc));
    Y.applyUpdate(doc, Y.encodeStateAsUpdate(other));
  };
  return { other, meet };
}

/** Where the middle of a node is on the page. */
function middle(doc: Y.Doc, id: string) {
  const nodes = readNodes(doc);
  const node = nodeOf(doc, id);
  const [a, b, c, d, e, f] = pageMatrix(node, (it) => nodes.get(it));
  const [x, y] = [node.width / 2, node.height / 2];
  return [a * x + c * y + e, b * x + d * y + f].map((it) => Math.round(it * 1000) / 1000);
}

test("two people who open a new canvas get one page together", () => {
  const doc = new Y.Doc();
  const { other, meet } = colleague(doc);
  ensurePage(doc);
  ensurePage(other);
  meet();
  expect(readPages(doc)).toEqual([expect.objectContaining({ id: FIRST_PAGE, name: "Page 1" })]);
  expect(readPages(other)).toEqual(readPages(doc));
});

test("a page goes with what is on it, but the last one stays", () => {
  const doc = newDoc();
  const second = addPage(doc, "Two");
  const kept = createNode(doc, rect());
  createNode(doc, rect({ pageId: second }));
  deletePage(doc, second);
  deletePage(doc, FIRST_PAGE);
  expect(readPages(doc).map((it) => it.id)).toEqual([FIRST_PAGE]);
  expect([...readNodes(doc).keys()]).toEqual([kept]);
});

test("each edit is one step to undo, and leaves the edits of others", () => {
  const doc = newDoc();
  const { nodes, pages } = canvasRoots(doc);
  const undo = new Y.UndoManager([nodes, pages], {
    trackedOrigins: new Set([LOCAL_ORIGIN]),
    captureTimeout: 0,
  });
  const { other, meet } = colleague(doc);
  const mine = createNode(doc, rect({ name: "mine" }));
  const theirs = createNode(other, rect({ name: "theirs" }));
  meet();
  updateNodes(doc, new Map([[mine, { x: 7, style: { fill: "#ff0000", strokeWidth: 3 } }]]));
  expect(undo.undoStack).toHaveLength(2);
  undo.undo();
  expect(nodeOf(doc, mine)).toMatchObject({ x: 0, style: { strokeWidth: 1 } });
  undo.undo();
  expect([...readNodes(doc).keys()]).toEqual([theirs]);
  undo.redo();
  expect(readNodes(doc).size).toBe(2);
});

test("writes only what is different", () => {
  const doc = newDoc();
  const id = createNode(doc, rect({ x: 5 }));
  let updates = 0;
  doc.on("update", () => updates++);
  updateNodes(doc, new Map([[id, { x: 5, width: 100, style: { strokeWidth: 1 } }]]));
  expect(updates).toBe(0);
});

test("two people change the fill and the border of one shape", () => {
  const doc = newDoc();
  const id = createNode(doc, rect());
  const { other, meet } = colleague(doc);
  meet();
  updateNodes(doc, new Map([[id, { style: { fill: "#111111" } }]]));
  updateNodes(other, new Map([[id, { style: { stroke: "#222222" } }]]));
  meet();
  expect(nodeOf(doc, id).style).toMatchObject({ fill: "#111111", stroke: "#222222" });
  updateNodes(doc, new Map([[id, { style: { fill: null } }]]));
  expect(nodeOf(doc, id).style.fill).toBeUndefined();
});

describe("frames", () => {
  test("keep a node in place when it goes in and out, even when turned", () => {
    const doc = newDoc();
    const outer = createNode(doc, {
      ...rect({ x: 300, y: 100, width: 400, height: 300 }),
      type: "frame",
    });
    const inner = createNode(doc, {
      ...rect({ x: 20, y: 30, width: 200, height: 100, parentId: outer }),
      type: "frame",
    });
    updateNodes(
      doc,
      new Map([
        [outer, { rotation: 30 }],
        [inner, { rotation: 15 }],
      ]),
    );
    const id = createNode(doc, rect({ x: 400, y: 200, rotation: 10 }));
    const before = middle(doc, id);
    setParent(doc, [id], inner);
    expect(nodeOf(doc, id)).toMatchObject({ parentId: inner, rotation: -35 });
    expect(middle(doc, id)).toEqual(before);
    moveNodes(doc, [id], { x: 10, y: 0 });
    expect(middle(doc, id)).toEqual([(before[0] ?? 0) + 10, before[1]]);
    setParent(doc, [id], null);
    expect(nodeOf(doc, id).parentId).toBeNull();
    expect(nodeOf(doc, id).rotation).toBeCloseTo(10);
  });

  test("move what is in them once, and cannot go into themselves", () => {
    const doc = newDoc();
    const outer = createNode(doc, { ...rect(), type: "frame" });
    const inner = createNode(doc, { ...rect({ parentId: outer }), type: "frame" });
    moveNodes(doc, [outer, inner], { x: 10, y: 0 });
    expect(nodeOf(doc, inner).x).toBe(0);
    setParent(doc, [outer], inner);
    expect(nodeOf(doc, outer).parentId).toBeNull();
  });

  test("two that are moved into each other at the same moment stay visible", () => {
    const doc = newDoc();
    const a = createNode(doc, { ...rect(), type: "frame" });
    const b = createNode(doc, { ...rect(), type: "frame" });
    const { other, meet } = colleague(doc);
    setParent(doc, [a], b);
    setParent(other, [b], a);
    meet();
    const parents = [a, b].map((it) => nodeOf(doc, it).parentId);
    expect(parents.filter((it) => it === null)).toHaveLength(1);
    expect(readNodes(other)).toEqual(readNodes(doc));
    moveNodes(doc, [a, b], { x: 1, y: 1 });
    deleteNodes(doc, [a, b]);
    expect(readNodes(doc).size).toBe(0);
  });

  test("take their content and its connectors with them", () => {
    const doc = newDoc();
    const frame = createNode(doc, { ...rect(), type: "frame" });
    const child = createNode(doc, rect({ parentId: frame }));
    const free = createNode(doc, rect());
    const line = (from: string, to: string) =>
      createNode(doc, {
        ...rect({ from: { nodeId: from, anchor: "top" }, to: { nodeId: to, anchor: "left" } }),
        type: "connector",
      });
    line(child, free);
    const kept = line(free, free);
    deleteNodes(doc, [frame]);
    expect([...readNodes(doc).keys()].sort()).toEqual([free, kept].sort());
  });
});

describe("stacking order", () => {
  test("goes to the front and the back, and one step at a time", () => {
    const doc = newDoc();
    const [a = "", b = "", c = "", d = ""] = ["a", "b", "c", "d"].map((name) =>
      createNode(doc, rect({ name })),
    );
    expect(order(doc)).toEqual(["a", "b", "c", "d"]);
    arrange(doc, [a, c], "front");
    expect(order(doc)).toEqual(["b", "d", "a", "c"]);
    arrange(doc, [c], "back");
    expect(order(doc)).toEqual(["c", "b", "d", "a"]);
    arrange(doc, [b], "forward");
    expect(order(doc)).toEqual(["c", "d", "b", "a"]);
    arrange(doc, [b], "backward");
    expect(order(doc)).toEqual(["c", "b", "d", "a"]);
    arrange(doc, [a], "forward");
    arrange(doc, [c], "backward");
    expect(order(doc)).toEqual(["c", "b", "d", "a"]);
    expect(nodeOf(doc, d).z > nodeOf(doc, b).z).toBe(true);
  });

  test("works again after two people took the same place", () => {
    const doc = newDoc();
    createNode(doc, rect({ name: "low" }));
    const { other, meet } = colleague(doc);
    createNode(doc, rect({ name: "x" }));
    createNode(other, rect({ name: "x" }));
    meet();
    const low = [...readNodes(doc).values()].find((it) => it.name === "low");
    arrange(doc, [low?.id ?? ""], "forward");
    expect(order(doc)).toEqual(["x", "low", "x"]);
    meet();
    expect(order(other)).toEqual(order(doc));
  });

  test("survives an order that makes no sense", () => {
    const doc = newDoc();
    const id = createNode(doc, rect({ name: "odd" }));
    canvasRoots(doc).nodes.get(id)?.set("z", "!!");
    createNode(doc, rect({ name: "new" }));
    expect(order(doc)).toEqual(["odd", "new"]);
  });
});

describe("text", () => {
  test("keeps what someone else types at the same moment", () => {
    const doc = newDoc();
    const id = createNode(doc, { ...rect({ text: "hello world" }), type: "text" });
    const { other, meet } = colleague(doc);
    setText(doc, id, "hello, world");
    setText(other, id, "hello world!");
    meet();
    expect(nodeOf(doc, id)).toMatchObject({ text: "hello, world!" });
  });

  test("finds the smallest change, and never cuts an emoji in half", () => {
    expect(textChange("abcd", "abXd")).toEqual({ start: 2, removed: 1, added: "X" });
    expect(textChange("aa", "aaa")).toEqual({ start: 2, removed: 0, added: "a" });
    expect(textChange("a😀b", "a😁b")).toEqual({ start: 1, removed: 2, added: "😁" });
    expect(textChange("😀", "😀😀")).toEqual({ start: 2, removed: 0, added: "😀" });
    // U+1F600 and U+1FA00 end in the same half.
    expect(textChange("\u{1F600}", "\u{1FA00}")).toEqual({
      start: 0,
      removed: 2,
      added: "\u{1FA00}",
    });
  });
});

describe("copies", () => {
  test("get new ids, keep their frame, and leave other connectors loose", () => {
    const doc = newDoc();
    const frame = createNode(doc, { ...rect({ x: 100, y: 100 }), type: "frame" });
    const child = createNode(doc, { ...rect({ parentId: frame, x: 5, text: "hi" }), type: "text" });
    const other = createNode(doc, rect({ x: 500, y: 0 }));
    const line = createNode(doc, {
      ...rect({
        from: { nodeId: child, anchor: "right" },
        to: { nodeId: other, anchor: "left" },
      }),
      type: "connector",
    });
    const copies = readCopies(
      JSON.parse(JSON.stringify(copyNodes(doc, "d", [frame, child, line]))),
    );
    if (!copies) throw new Error("Nothing was copied");
    const ids = pasteNodes(doc, copies, { pageId: FIRST_PAGE, by: { x: 10, y: 20 } });
    const pasted = ids.map((it) => nodeOf(doc, it));
    expect(pasted[0]).toMatchObject({ type: "frame", x: 110, y: 120 });
    const text = [...readNodes(doc).values()].find((it) => it.parentId === ids[0]);
    expect(text).toMatchObject({ type: "text", text: "hi", x: 5 });
    expect(pasted[1]).toMatchObject({
      from: { nodeId: text?.id, anchor: "right" },
      to: { x: 560, y: 45 },
    });
    setText(doc, text?.id ?? "", "changed");
    expect(nodeOf(doc, child)).toMatchObject({ text: "hi" });
  });

  test("of a node in a frame go where it is on the page", () => {
    const doc = newDoc();
    const frame = createNode(doc, { ...rect({ x: 100, y: 100 }), type: "frame" });
    const child = createNode(doc, rect({ parentId: frame, x: 5, y: 6 }));
    expect(copyNodes(doc, "d", [child]).nodes).toEqual([
      expect.objectContaining({ parentId: null, x: 105, y: 106 }),
    ]);
  });

  test("of something else are refused", () => {
    expect(readCopies(null)).toBeNull();
    expect(readCopies({ documentId: "d", nodes: "x" })).toBeNull();
    expect(readCopies({ documentId: "d", nodes: [null, { id: "a", type: "script" }] })).toBeNull();
  });
});

describe("an older version", () => {
  /** The document as it is now, on its own. */
  const versionOf = (doc: Y.Doc) => {
    const copy = new Y.Doc();
    Y.applyUpdate(copy, Y.encodeStateAsUpdate(doc));
    return copy;
  };
  const contentOf = (doc: Y.Doc) => ({ pages: readPages(doc), nodes: readNodes(doc) });

  test("comes back with its ids, order and texts, and can be undone", () => {
    const doc = newDoc();
    const frame = createNode(doc, { ...rect(), type: "frame" });
    const text = createNode(doc, { ...rect({ parentId: frame, text: "old" }), type: "text" });
    const gone = createNode(doc, rect({ style: { fill: "#112233" } }));
    const second = addPage(doc, "Second");
    const old = versionOf(doc);

    deleteNodes(doc, [gone]);
    deletePage(doc, second);
    setText(doc, text, "new");
    updateNodes(doc, new Map([[frame, { x: 77 }]]));
    createNode(doc, rect());
    addPage(doc, "Third");
    const before = contentOf(doc);

    const { nodes, pages, pageOrder } = canvasRoots(doc);
    const undo = new Y.UndoManager([nodes, pages, pageOrder], {
      trackedOrigins: new Set([LOCAL_ORIGIN]),
    });
    replaceContent(doc, old);
    expect(contentOf(doc)).toEqual(contentOf(old));
    setText(doc, text, "older");
    expect(nodeOf(doc, text)).toMatchObject({ text: "older" });
    undo.undo();
    expect(contentOf(doc)).toEqual(before);
  });

  test("writes nothing when nothing differs", () => {
    const doc = newDoc();
    createNode(doc, rect({ style: { stroke: "#112233", fill: "#445566" } }));
    let updates = 0;
    doc.on("update", () => updates++);
    replaceContent(doc, versionOf(doc));
    expect(updates).toBe(0);
  });
});
