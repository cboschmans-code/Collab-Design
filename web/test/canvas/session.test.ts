import {
  canvasRoots,
  createNode,
  ensurePage,
  FIRST_PAGE,
  setParent,
  setText,
  textOf,
  updateNodes,
} from "@collab/canvas-model";
import { createApiClients } from "@collab/api-client";
import { Blob as NodeBlob, File as NodeFile } from "node:buffer";
import { beforeEach, describe, expect, test, vi } from "vitest";
import * as Y from "yjs";
import { peersOf, PresenceSender } from "@/features/canvas/session/presence";
import { restTransport } from "@/features/canvas/session/restTransport";
import type { TransportEvent } from "@/features/canvas/session/transport";
import { bindText } from "@/features/canvas/overlay/textBinding";
import { canvasCopyName, clearCanvasCopies } from "@/shared/lib";
import { Awareness } from "y-protocols/awareness";
import { GRACE, id } from "../chat/samples";
import { add, openCanvas, stateWith } from "./canvas";

const rect = { type: "rect", pageId: FIRST_PAGE, x: 0, y: 0, width: 10, height: 10 } as const;

describe("who may edit", () => {
  test("nobody, until the newest version is here", () => {
    const { session, tell } = openCanvas();
    expect(session.readOnly()).toBe("loading");
    expect(session.edit(() => 1)).toBeNull();
    tell({ type: "synced" });
    expect(session.edit(() => 1)).toBe(1);
  });

  test("each limit says why, and goes away again", () => {
    const { session, tell, status } = openCanvas();
    tell({ type: "synced" });
    tell({ type: "paused" });
    expect(session.readOnly()).toBe("paused");
    tell({ type: "synced" });
    tell({ type: "editor-limit", max: 50 });
    expect(session.readOnly()).toBe("editor-limit");
    status.setState({ online: false });
    expect(session.readOnly()).toBeNull();
    tell({ type: "editor-limit", max: 50 });
    tell({ type: "access", access: "EDIT" });
    expect(session.readOnly()).toBeNull();
  });

  test("a new canvas gets its page from the first who may edit", () => {
    const { session, tell } = openCanvas("VIEW");
    canvasRoots(session.doc).pages.delete(FIRST_PAGE);
    tell({ type: "synced" });
    expect(session.view.pages).toHaveLength(0);
    tell({ type: "access", access: "EDIT" });
    expect(session.view.pages).toHaveLength(1);
  });

  test("opens again when the server refuses edits that are on their way", () => {
    const { session, tell, status, disconnect } = openCanvas();
    tell({ type: "synced" });
    tell({ type: "access", access: "VIEW" });
    expect(session.state.getState().ended).toBeNull();
    tell({ type: "access", access: "EDIT" });
    status.setState({ saved: false });
    tell({ type: "access", access: "VIEW" });
    expect(session.state.getState().ended).toBe("mode-changed");
    expect(disconnect).toHaveBeenCalled();
  });
});

test("what is typed without a pause is one step to undo, apart from what came before", () => {
  const { session, tell } = openCanvas();
  tell({ type: "synced" });
  const text = add(session, { type: "text" });
  session.type((doc) => setText(doc, text, "a"));
  session.type((doc) => setText(doc, text, "ab"));
  session.undo();
  expect(session.view.node(text)).toMatchObject({ text: "" });
  expect(session.state.getState().canUndo).toBe(true);
  expect(session.state.getState().canRedo).toBe(true);
});

test("the view follows edits, and says what changed", () => {
  const { session, tell } = openCanvas();
  tell({ type: "synced" });
  const frame = add(session, { type: "frame" });
  const child = add(session);
  const other = add(session);
  const before = session.view.node(other);
  const seen: string[][] = [];
  session.view.subscribe((ids) => seen.push([...ids]));
  session.edit((doc) => setParent(doc, [child], frame));
  expect(seen).toEqual([[child]]);
  expect(session.view.node(other)).toBe(before);
  expect(
    session.view
      .tree(FIRST_PAGE)
      .children.get(frame)
      ?.map((it) => it.id),
  ).toEqual([child]);
  // Someone deletes the frame while it still has something in it.
  session.doc.transact(() => canvasRoots(session.doc).nodes.delete(frame));
  expect(session.view.node(frame)).toBeUndefined();
  expect(session.view.node(child)?.parentId).toBeNull();
  expect(seen[1]?.sort()).toEqual([frame, child].sort());
});

describe("one person at a time", () => {
  beforeEach(async () => {
    // The fetch of Node does not know the forms of jsdom.
    const headers = { "Content-Type": "application/x-www-form-urlencoded" };
    const form = await new Response("", { headers }).formData();
    vi.stubGlobal("FormData", form.constructor);
    vi.stubGlobal("Blob", NodeBlob);
    vi.stubGlobal("File", NodeFile);
  });

  function server() {
    const stored = { version: 1, doc: new Y.Doc(), puts: 0 };
    ensurePage(stored.doc);
    const answers: (() => Response)[] = [];
    const api = createApiClients({
      baseUrl: "http://localhost",
      fetch: async (request) => {
        if (request.method === "GET") {
          return new Response(Uint8Array.from(Y.encodeStateAsUpdate(stored.doc)), {
            headers: { "X-Snapshot-Version": String(stored.version) },
          });
        }
        stored.puts++;
        const answer = answers.shift();
        if (answer) return answer();
        const form = await request.formData();
        if (Number(form.get("baseVersion")) !== stored.version) {
          return Response.json({ code: "STALE_BASE_VERSION" }, { status: 409 });
        }
        const state = form.get("state") as Blob;
        Y.applyUpdate(stored.doc, new Uint8Array(await state.arrayBuffer()));
        stored.version++;
        return Response.json({ snapshotVersion: stored.version, overSoftLimit: false });
      },
    });
    const doc = new Y.Doc();
    const events: TransportEvent[] = [];
    const onEvent = (event: TransportEvent) => events.push(event);
    const transport = restTransport({ api, documentId: id(1), doc, onEvent });
    const open = async () => {
      transport.connect();
      await vi.waitFor(() => expect(events).toContainEqual({ type: "synced" }));
    };
    return { stored, answers, doc, events, transport, open };
  }

  test("saves on leaving, and merges with what someone else saved", async () => {
    const { stored, doc, transport, open } = server();
    await open();
    createNode(doc, rect);
    expect(transport.status.getState().saved).toBe(false);
    createNode(stored.doc, rect);
    stored.version = 7;
    await transport.disconnect();
    expect(canvasRoots(stored.doc).nodes.size).toBe(2);
    expect(stored.version).toBe(8);
    expect(transport.status.getState().saved).toBe(true);
  });

  test("does not save when nothing changed", async () => {
    const { stored, transport, open } = server();
    await open();
    await transport.disconnect();
    expect(stored.puts).toBe(0);
  });

  test("saves five seconds after a change, and tries again later when that fails", async () => {
    const { stored, answers, doc, transport, open } = server();
    await open();
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout", "Date"] });
    answers.push(() => new Response(null, { status: 503 }));
    createNode(doc, rect);
    await vi.advanceTimersByTimeAsync(4_900);
    expect(stored.puts).toBe(0);
    await vi.advanceTimersByTimeAsync(200);
    vi.useRealTimers();
    await vi.waitFor(() => expect(transport.status.getState().online).toBe(false));
    expect(canvasRoots(stored.doc).nodes.size).toBe(0);
    await transport.disconnect();
    expect(canvasRoots(stored.doc).nodes.size).toBe(1);
  });

  test("opens the other way when working together was turned on", async () => {
    const { answers, doc, events, transport, open } = server();
    await open();
    answers.push(() => Response.json({ code: "COLLABORATION_ON" }, { status: 423 }));
    createNode(doc, rect);
    vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    document.dispatchEvent(new Event("visibilitychange"));
    await vi.waitFor(() => expect(events).toContainEqual({ type: "ended", why: "mode-changed" }));
    vi.restoreAllMocks();
    await transport.disconnect();
  });
});

describe("others", () => {
  test("are shown as far as what they send makes sense", () => {
    const [mine, theirs] = [new Awareness(new Y.Doc()), new Awareness(new Y.Doc())];
    const state = { user: { id: GRACE, name: "Grace" }, cursor: { pageId: 5 }, selection: ["a"] };
    mine.states.set(theirs.clientID, state);
    mine.states.set(1, { cursor: null });
    const [grace, ...rest] = peersOf(mine);
    expect(rest).toEqual([]);
    expect(grace).toMatchObject({ user: { name: "Grace" }, cursor: null, selection: ["a"] });
    expect(grace?.colour).toMatch(/^#/);
  });

  test("hear of us at most 20 times per second", () => {
    vi.useFakeTimers();
    const awareness = new Awareness(new Y.Doc());
    const sender = new PresenceSender(awareness, { id: GRACE, name: "Grace" });
    let sent = 0;
    awareness.on("update", () => sent++);
    for (let i = 0; i < 100; i++) {
      sender.send({ cursor: { pageId: "p", x: i, y: 0 } });
      vi.advanceTimersByTime(10);
    }
    expect(sent).toBeLessThanOrEqual(21);
    expect(sent).toBeGreaterThan(15);
    vi.advanceTimersByTime(100);
    expect(awareness.getLocalState()?.["cursor"]).toEqual({ pageId: "p", x: 99, y: 0 });
    awareness.destroy();
  });
});

describe("typing in a text", () => {
  function field(text: string) {
    let node = "";
    const doc = new Y.Doc();
    Y.applyUpdate(
      doc,
      stateWith((it) => {
        ensurePage(it);
        node = createNode(it, { ...rect, type: "text", text });
      }),
    );
    const element = document.createElement("textarea");
    const stop = bindText(element, doc, node, (change) => change(doc));
    const typed = (value: string, caret = value.length) => {
      element.value = value;
      element.setSelectionRange(caret, caret);
      element.dispatchEvent(new Event("input"));
    };
    const read = () => textOf(doc, node)?.toJSON();
    return { doc, node, element, stop, typed, read };
  }

  test("goes both ways, and the caret stays at its place", () => {
    const { doc, node, element, typed, read, stop } = field("hello");
    typed("hello you");
    expect(read()).toBe("hello you");
    element.setSelectionRange(7, 7);
    setText(doc, node, "oh, hello you");
    expect(element.value).toBe("oh, hello you");
    expect(element.selectionStart).toBe(11);
    setText(doc, node, "oh, hello you!");
    expect(element.selectionStart).toBe(11);
    stop();
    setText(doc, node, "");
    expect(element.value).toBe("oh, hello you!");
  });

  test("does not disturb who composes a character, and loses nothing", () => {
    const { doc, node, element, typed, read } = field("abc");
    element.dispatchEvent(new Event("compositionstart"));
    typed("abc´");
    setText(doc, node, "xyz abc");
    expect(element.value).toBe("abc´");
    element.value = "abcé";
    element.dispatchEvent(new Event("compositionend"));
    expect(read()).toBe("xyz abcé");
    expect(element.value).toBe("xyz abcé");
    expect(element.selectionStart).toBe(8);
  });
});

test("signing out removes the copies of canvases, and nothing else", async () => {
  const make = (name: string) =>
    new Promise<void>((resolve) => {
      const request = indexedDB.open(name);
      request.onsuccess = () => {
        request.result.close();
        resolve();
      };
    });
  await Promise.all([make(canvasCopyName("u", "d")), make("keyval-store")]);
  await clearCanvasCopies();
  expect((await indexedDB.databases()).map((it) => it.name)).toEqual(["keyval-store"]);
});

test("changes of a node that was deleted meanwhile are left out", () => {
  const { session, tell } = openCanvas();
  tell({ type: "synced" });
  session.edit((doc) => updateNodes(doc, new Map([["gone", { x: 5 }]])));
  expect(session.view.node("gone")).toBeUndefined();
});
