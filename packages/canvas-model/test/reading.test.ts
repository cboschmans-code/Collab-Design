import { describe, expect, test } from "vitest";
import * as Y from "yjs";
import {
  buildProjection,
  connectorPath,
  type ConnectorEnd,
  createNode,
  ensurePage,
  FIRST_PAGE,
  getterOf,
  type PlainNode,
  type Point,
  readNode,
  updateNodes,
} from "../src/index.js";

const read = (fields: object) => readNode("n", getterOf(fields) ?? (() => undefined));
const box = { type: "rect", pageId: "p", x: 1, y: 2, width: 3, height: 4 };

describe("reading a node", () => {
  test("fills in what is missing", () => {
    expect(read(box)).toEqual({
      ...box,
      id: "n",
      parentId: null,
      name: "Rectangle",
      rotation: 0,
      z: "",
      opacity: 1,
      visible: true,
      locked: false,
      style: { strokeWidth: 1, cornerRadius: 0 },
    });
  });

  test.each([
    { ...box, type: "script" },
    { ...box, type: "toString" },
    { ...box, x: "1" },
    { ...box, width: Infinity },
    { ...box, pageId: 3 },
    { ...box, type: "connector", from: { nodeId: "a", anchor: "middle" }, to: { x: 1, y: 1 } },
  ])("leaves out what cannot be drawn: %j", (fields) => {
    expect(read(fields)).toBeNull();
  });

  test("does not trust any other field", () => {
    const node = read({
      ...box,
      type: "text",
      text: 5,
      x: 1e300,
      width: -5,
      opacity: 9,
      rotation: "a lot",
      fontFamily: "x; background: url(//evil)",
      fontSize: -1,
      style: { fill: "url(//evil)", stroke: "red", strokeWidth: NaN },
    });
    expect(node).toMatchObject({
      text: "",
      x: 1_000_000,
      width: 0,
      opacity: 1,
      rotation: 0,
      fontFamily: "Sans",
      fontSize: 1,
      style: { strokeWidth: 1, cornerRadius: 0 },
    });
    expect(node?.style.fill).toBeUndefined();
  });
});

describe("connectors", () => {
  const at = (id: string, x: number, y: number, rotation = 0) =>
    read({ ...box, x, y, width: 100, height: 100, rotation, name: id }) as PlainNode;
  const path = (from: ConnectorEnd, to: ConnectorEnd, nodes: Record<string, PlainNode>) => {
    const line = read({ ...box, type: "connector", from, to });
    if (line?.type !== "connector") throw new Error("Not a connector");
    return connectorPath(line, (id) => nodes[id]);
  };
  const isStraight = (points: Point[]) =>
    points.every((it, i) => {
      const next = points[i + 1];
      return !next || (it.x === next.x) !== (it.y === next.y);
    });

  test("go straight when they can", () => {
    const nodes = { a: at("a", 0, 0), b: at("b", 300, 0) };
    const line = path({ nodeId: "a", anchor: "right" }, { nodeId: "b", anchor: "left" }, nodes);
    expect(line).toEqual([
      { x: 100, y: 50 },
      { x: 300, y: 50 },
    ]);
  });

  test("go around the nodes they connect, whatever the anchors", () => {
    const anchors = ["top", "right", "bottom", "left"] as const;
    const places: [number, number][] = [
      [300, 0],
      [-300, 40],
      [0, 300],
      [170, -260],
      [200, 200],
    ];
    for (const [x, y] of places) {
      const nodes = { a: at("a", 0, 0), b: at("b", x, y) };
      for (const from of anchors) {
        for (const to of anchors) {
          const line = path({ nodeId: "a", anchor: from }, { nodeId: "b", anchor: to }, nodes);
          expect(line && isStraight(line)).toBe(true);
          const inside = (line ?? []).some((p) =>
            Object.values(nodes).some(
              (it) => p.x > it.x && p.x < it.x + 100 && p.y > it.y && p.y < it.y + 100,
            ),
          );
          expect(inside).toBe(false);
        }
      }
    }
  });

  test("leave a turned node on the side where the anchor is now", () => {
    const line = path({ nodeId: "a", anchor: "top" }, { x: 400, y: 50 }, { a: at("a", 0, 0, 90) });
    expect(line?.[0]?.x).toBeCloseTo(100);
    expect(line?.[0]?.y).toBeCloseTo(50);
    expect(Math.max(...(line ?? []).map((it) => it.y))).toBeCloseTo(50);
  });

  test("are gone when a node is", () => {
    expect(path({ nodeId: "a", anchor: "top" }, { x: 0, y: 0 }, {})).toBeNull();
  });

  test("have the bounds of where they are now in the projection", () => {
    const doc = new Y.Doc();
    ensurePage(doc);
    const shape = { type: "rect", pageId: FIRST_PAGE, x: 0, y: 0, width: 10, height: 10 } as const;
    const id = createNode(doc, shape);
    const from = { nodeId: id, anchor: "right" } as const;
    createNode(doc, { ...shape, type: "connector", from, to: { x: 100, y: 5 } });
    updateNodes(doc, new Map([[id, { x: -50 }]]));
    const layers = buildProjection(doc, "d").projection.pages[0]?.layers;
    expect(layers?.find((it) => it.type === "connector")?.bounds).toEqual([-40, 5, 140, 0]);
  });
});
