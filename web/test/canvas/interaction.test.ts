import { FIRST_PAGE } from "@collab/canvas-model";
import { describe, expect, test } from "vitest";
import {
  handlePoint,
  resized,
  selectionFrame,
  turned,
} from "@/features/canvas/interaction/handles";
import { onShortcut } from "@/features/canvas/interaction/shortcuts";
import { snap } from "@/features/canvas/interaction/snapping";
import { add, click, drag, openCanvas } from "./canvas";

function ready() {
  const canvas = openCanvas();
  canvas.tell({ type: "synced" });
  const node = (id: string) => {
    const found = canvas.session.view.node(id);
    if (!found) throw new Error("Gone");
    return found;
  };
  return { ...canvas, node, selection: () => canvas.editor.getState().selection };
}

describe("selecting", () => {
  test("a click takes what is in front, and Shift adds or removes", () => {
    const { session, interaction, selection } = ready();
    const back = add(session);
    const front = add(session, { x: 50, type: "ellipse" });
    click(interaction, [75, 50]);
    expect(selection()).toEqual([front]);
    // In the box of the ellipse, but outside its curve.
    click(interaction, [60, 9]);
    expect(selection()).toEqual([back]);
    click(interaction, [120, 50], { shift: true });
    expect(selection()).toEqual([back, front]);
    click(interaction, [120, 50]);
    expect(selection()).toEqual([front]);
    click(interaction, [120, 50], { shift: true });
    expect(selection()).toEqual([]);
  });

  test("a marquee takes what it touches, but a frame only as a whole", () => {
    const { session, interaction, selection } = ready();
    const frame = add(session, { type: "frame", x: 0, y: 0, width: 400, height: 400 });
    const inside = add(session, { x: 300, y: 300, parentId: frame, width: 20, height: 20 });
    const beside = add(session, { x: 500, y: 300 });
    const locked = add(session, { x: 500, y: 300, locked: true });
    const hidden = add(session, { x: 500, y: 300, visible: false });
    drag(interaction, [700, 310], [310, 290]);
    expect(selection()).toEqual([inside, beside]);
    drag(interaction, [-10, -10], [900, 900]);
    expect(selection()).toEqual([frame, beside]);
    expect([locked, hidden].some((it) => selection().includes(it))).toBe(false);
  });

  test("what a frame cuts off cannot be clicked", () => {
    const { session, interaction, selection } = ready();
    const frame = add(session, { type: "frame" });
    const child = add(session, { x: 80, y: 0, parentId: frame });
    click(interaction, [150, 50]);
    expect(selection()).toEqual([]);
    drag(interaction, [170, 90], [120, 10]);
    expect(selection()).toEqual([]);
    click(interaction, [90, 50]);
    expect(selection()).toEqual([child]);
  });
});

describe("dragging", () => {
  test("is a preview for everyone until the end, and one step to undo", () => {
    const { session, interaction, editor, send, node } = ready();
    const id = add(session);
    let updates = 0;
    session.doc.on("update", () => updates++);
    const keys = { shift: false, ctrl: false };
    interaction.down({ x: 10, y: 10 }, keys);
    interaction.move({ x: 60, y: 30 }, keys);
    expect(editor.getState().preview.get(id)).toEqual({ x: 50, y: 20 });
    expect(send).toHaveBeenLastCalledWith({ drag: { nodeIds: [id], dx: 50, dy: 20 } });
    expect(node(id).x).toBe(0);
    expect(updates).toBe(0);
    interaction.up({ x: 60, y: 30 }, keys);
    expect(node(id)).toMatchObject({ x: 50, y: 20 });
    expect(updates).toBe(1);
    expect(send).toHaveBeenLastCalledWith({ drag: null });
    expect(editor.getState().preview.size).toBe(0);
    session.undo();
    expect(node(id)).toMatchObject({ x: 0, y: 0 });
  });

  test("into a frame puts it in there, and out of it takes it out", () => {
    const { session, interaction, node } = ready();
    const frame = add(session, { type: "frame", x: 500, y: 0, width: 300, height: 300 });
    const id = add(session);
    drag(interaction, [10, 10], [610, 110], { ctrl: true });
    expect(node(id)).toMatchObject({ parentId: frame, x: 100, y: 100 });
    drag(interaction, [610, 110], [10, 110], { ctrl: true });
    expect(node(id)).toMatchObject({ parentId: null, x: 0, y: 100 });
  });

  test("lines up with others, unless Control is down", () => {
    const { session, interaction, node } = ready();
    add(session, { x: 300, y: 300 });
    const id = add(session);
    drag(interaction, [10, 10], [306, 10]);
    expect(node(id).x).toBe(300);
    session.undo();
    drag(interaction, [10, 10], [306, 10], { ctrl: true });
    expect(node(id).x).toBe(296);
  });

  test("Escape puts everything back", () => {
    const { session, interaction, node } = ready();
    const id = add(session);
    const keys = { shift: false, ctrl: false };
    interaction.down({ x: 10, y: 10 }, keys);
    interaction.move({ x: 60, y: 30 }, keys);
    interaction.cancel();
    interaction.up({ x: 60, y: 30 }, keys);
    expect(node(id).x).toBe(0);
  });
});

describe("drawing", () => {
  test("a drag gives the size, a click 100 by 100", () => {
    const { interaction, editor, node, selection } = ready();
    editor.setState({ tool: "ellipse" });
    drag(interaction, [50, 60], [10, 20]);
    expect(node(selection()[0] ?? "")).toMatchObject({ type: "ellipse", x: 10, y: 20, width: 40 });
    expect(editor.getState().tool).toBe("select");
    editor.setState({ tool: "rect" });
    click(interaction, [200, 200]);
    expect(node(selection()[0] ?? "")).toMatchObject({ x: 200, width: 100, height: 100 });
  });

  test("a frame takes in what it is drawn around, as one step", () => {
    const { session, interaction, editor, node, selection } = ready();
    const inside = add(session, { x: 20, y: 20, width: 10, height: 10 });
    const half = add(session, { x: 90, y: 20, width: 50, height: 10 });
    editor.setState({ tool: "frame" });
    drag(interaction, [10, 10], [110, 110]);
    const [frame] = selection();
    expect(node(inside)).toMatchObject({ parentId: frame, x: 10, y: 10 });
    expect(node(half).parentId).toBeNull();
    session.undo();
    expect(node(inside)).toMatchObject({ parentId: null, x: 20, y: 20 });
  });

  test("a connector hangs on the nearest side of a node, or on a point", () => {
    const { session, interaction, editor, node, selection } = ready();
    const a = add(session);
    const b = add(session, { x: 300 });
    editor.setState({ tool: "connector" });
    drag(interaction, [98, 50], [302, 50]);
    const [line = ""] = selection();
    expect(node(line)).toMatchObject({
      from: { nodeId: a, anchor: "right" },
      to: { nodeId: b, anchor: "left" },
    });
    // Its end can be taken elsewhere, but not to where it starts.
    drag(interaction, [300, 50], [250, 200]);
    expect(node(line)).toMatchObject({ to: { x: 250, y: 200 } });
    drag(interaction, [250, 200], [50, 5]);
    expect(node(line)).toMatchObject({ to: { x: 250, y: 200 } });
  });

  test("a text without text does not stay", () => {
    const { session, commands, interaction, editor, node } = ready();
    editor.setState({ tool: "text" });
    click(interaction, [5, 5]);
    const id = editor.getState().editing ?? "";
    expect(node(id)).toMatchObject({ type: "text", x: 5 });
    commands.removeIfEmpty(id);
    expect(session.view.node(id)).toBeUndefined();
  });
});

describe("resizing and turning", () => {
  test("keeps the opposite corner in place, also of a turned shape", () => {
    const { session, node } = ready();
    const id = add(session, { x: 100, y: 100, rotation: 90 });
    const lookup = session.view.node;
    // Turned by 90°, its south-east corner is at the bottom left.
    const shape = resized(node(id), "se", { x: 50, y: 300 }, { keepRatio: false, lookup });
    expect([shape.width, shape.height].map(Math.round)).toEqual([200, 150]);
    const frame = selectionFrame([{ ...node(id), ...shape }], lookup);
    const corner = frame && handlePoint(frame, "nw", 1);
    expect(corner?.x).toBeCloseTo(200);
    expect(corner?.y).toBeCloseTo(100);
  });

  test("keeps the ratio with Shift, and never turns inside out", () => {
    const { session, node } = ready();
    const id = add(session, { width: 100, height: 50 });
    const lookup = session.view.node;
    expect(resized(node(id), "e", { x: 200, y: 0 }, { keepRatio: true, lookup })).toMatchObject({
      x: 0,
      y: -25,
      width: 200,
      height: 100,
    });
    expect(resized(node(id), "se", { x: -50, y: -50 }, { keepRatio: false, lookup })).toMatchObject(
      { x: 0, y: 0, width: 1, height: 1 },
    );
  });

  test("a drag of a handle does it", () => {
    const { session, interaction, node } = ready();
    const id = add(session);
    click(interaction, [50, 50]);
    drag(interaction, [100, 100], [150, 120]);
    expect(node(id)).toMatchObject({ x: 0, y: 0, width: 150, height: 120 });
    drag(interaction, [75, -24], [400, 60]);
    expect(node(id).rotation).toBe(90);
    expect(turned(node(id), { x: 75, y: 200 }, true, session.view.node)).toBe(180);
  });
});

test("snapping says along which lines", () => {
  const box = { x: 3, y: 50, width: 10, height: 10 };
  const { by, guides } = snap(box, [{ x: 0, y: 200, width: 100, height: 100 }], 1);
  expect(by).toEqual({ x: -3, y: 0 });
  expect(guides).toEqual([{ axis: "x", at: 0, from: 50, to: 300 }]);
  expect(snap(box, [{ x: 0, y: 200, width: 100, height: 100 }], 4).by.x).toBe(0);
});

describe("keys", () => {
  function keyboard() {
    const canvas = ready();
    const done: string[] = [];
    const press = (key: string, more: KeyboardEventInit = {}) =>
      onShortcut(new KeyboardEvent("keydown", { key, ...more }), {
        ...canvas,
        fit: () => done.push("fit"),
        zoomBy: () => done.push("zoom"),
        zoomTo: () => done.push("zoom to"),
        canComment: true,
        chooseImage: () => done.push("image"),
      });
    return { ...canvas, press, done };
  }

  test("nudge, duplicate, order and delete", () => {
    const { session, commands, press, node, selection } = keyboard();
    const id = add(session);
    commands.select([id]);
    press("ArrowRight");
    press("ArrowDown", { shiftKey: true });
    expect(node(id)).toMatchObject({ x: 1, y: 10 });
    press("d", { ctrlKey: true });
    const [copy = ""] = selection();
    expect(node(copy)).toMatchObject({ x: 21, y: 30 });
    press("[");
    expect(node(copy).z < node(id).z).toBe(true);
    press("a", { ctrlKey: true });
    expect(selection()).toHaveLength(2);
    press("Delete");
    expect(session.view.tree(FIRST_PAGE).all).toHaveLength(0);
    press("z", { ctrlKey: true });
    expect(session.view.tree(FIRST_PAGE).all).toHaveLength(2);
    press("Z", { ctrlKey: true, shiftKey: true });
    expect(session.view.tree(FIRST_PAGE).all).toHaveLength(0);
  });

  test("choose tools, and leave what they do not know alone", () => {
    const { editor, tell, press, done } = keyboard();
    press("r");
    expect(editor.getState().tool).toBe("rect");
    press("K", { ctrlKey: true, shiftKey: true });
    expect(done).toEqual(["image"]);
    expect(press("k", { ctrlKey: true })).toBe(false);
    expect(press("x")).toBe(false);
    press("Escape");
    tell({ type: "access", access: "VIEW" });
    press("r");
    expect(editor.getState().tool).toBe("select");
    press("h");
    expect(editor.getState().tool).toBe("hand");
  });

  test("a locked node is only for the list of layers", () => {
    const { session, commands, press, node } = keyboard();
    const id = add(session, { locked: true });
    commands.select([id]);
    press("ArrowRight");
    press("Delete");
    expect(node(id).x).toBe(0);
  });
});
