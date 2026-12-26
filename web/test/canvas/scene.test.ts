import { updateNodes } from "@collab/canvas-model";
import { Graphics } from "pixi.js";
import { describe, expect, test } from "vitest";
import { SceneGraph } from "@/features/canvas/scene/SceneGraph";
import { add, openCanvas } from "./canvas";

/** Pixi without a screen: the objects are there, only nothing draws them. */
function scene() {
  const canvas = openCanvas();
  canvas.tell({ type: "synced" });
  const graph = new SceneGraph(canvas.session.view, { get: () => null }, { isReady: () => true });
  canvas.session.view.subscribe((ids) => graph.invalidate(ids));
  graph.showPage(canvas.editor.getState().pageId);
  const box = (id: string) => {
    const it = graph.container(id);
    if (!it) throw new Error("Not drawn");
    return it;
  };
  return { ...canvas, graph, box };
}

describe("the scene", () => {
  test("draws a page, and afterwards only what changed", () => {
    const { session, graph, box } = scene();
    const a = add(session, { x: 10, y: 20, rotation: 45, opacity: 0.5 });
    const b = add(session);
    expect(graph.update(1)).toBe(true);
    expect(graph.size).toBe(2);
    expect(box(a)).toMatchObject({ x: 60, y: 70, angle: 45, alpha: 0.5 });
    expect(graph.update(1)).toBe(false);
    const before = box(b);
    session.edit((doc) => updateNodes(doc, new Map([[a, { x: 0, visible: false }]])));
    expect(graph.update(1)).toBe(true);
    expect(box(a)).toMatchObject({ x: 50, visible: false });
    expect(box(b)).toBe(before);
  });

  test("puts nodes in their frame, in order, and cuts them off", () => {
    const { session, commands, graph, box } = scene();
    const frame = add(session, { type: "frame" });
    const [a, b] = [add(session), add(session)];
    commands.move([a, b], { x: 0, y: 0 }, frame);
    graph.update(1);
    const inside = box(a).parent;
    expect(inside?.parent).toBe(box(frame));
    expect(inside?.children).toEqual([box(a), box(b)]);
    expect(inside?.mask).toBeInstanceOf(Graphics);
    commands.select([a]);
    commands.arrange("front");
    commands.update([frame], { clipContent: false });
    graph.update(1);
    expect(inside?.children).toEqual([box(b), box(a)]);
    expect(inside?.mask).toBeFalsy();
  });

  test("keeps what leaves a frame that is deleted at the same moment", () => {
    const { session, commands, graph, box } = scene();
    const frame = add(session, { type: "frame" });
    const child = add(session, { parentId: frame });
    graph.update(1);
    commands.move([child], { x: 5, y: 0 }, null);
    commands.select([frame]);
    commands.remove();
    graph.update(1);
    expect(graph.size).toBe(1);
    expect(box(child).parent).toBe(graph.root);
    expect(box(child).destroyed).toBe(false);
  });

  test("moves connectors along with a preview, and back", () => {
    const { session, graph, box } = scene();
    const a = add(session);
    const line = add(session, {
      type: "connector",
      from: { nodeId: a, anchor: "right" },
      to: { x: 300, y: 50 },
    });
    graph.update(1);
    const left = () => Math.round(box(line).getLocalBounds().x);
    const before = left();
    graph.setPreview(new Map([[a, { x: 100 }]]));
    graph.update(1);
    expect(box(a).x).toBe(150);
    expect(left()).toBe(before + 100);
    graph.setPreview(new Map());
    graph.update(1);
    expect(left()).toBe(before);
  });

  test("leaves out what is off the screen, and another page altogether", () => {
    const { session, graph, box } = scene();
    const near = add(session);
    const far = add(session, { x: 5_000 });
    graph.update(1);
    graph.cull({ x: 0, y: 0, width: 800, height: 600 }, 1, 1);
    const isDrawn = (id: string) => box(id).children[0]?.visible;
    expect([near, far].map(isDrawn)).toEqual([true, false]);
    graph.cull({ x: 4_900, y: 0, width: 800, height: 600 }, 1, 1);
    expect([near, far].map(isDrawn)).toEqual([false, true]);
    graph.showPage("other");
    graph.update(1);
    expect(graph.size).toBe(0);
  });
});
