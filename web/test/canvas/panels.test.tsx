import type { CanvasThread } from "@collab/api-client";
import {
  canvasRoots,
  deleteNodes,
  FIRST_PAGE,
  replaceContent,
  updateNodes,
} from "@collab/canvas-model";
import { act, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { expect, test, vi } from "vitest";
import * as Y from "yjs";
import type { EditorStore } from "@/features/canvas/editorState";
import { EditorScreen } from "@/features/canvas/EditorScreen";
import { anchorAt, placeOf } from "@/features/canvas/interaction/commentPlace";
import { problem, type Serve, show } from "../app";
import { ADA, GRACE, id } from "../chat/samples";
import { add, canvas, openCanvas, workspace } from "./canvas";

// There is no WebGL here, so the canvas itself stays empty.
vi.mock("@/features/canvas/scene/CanvasStage", () => ({
  CanvasStage: { open: () => new Promise(() => undefined) },
}));

// The screen makes its own.
let editor: EditorStore;
vi.mock("@/features/canvas/editorState", async (original) => {
  const all = await original<typeof import("@/features/canvas/editorState")>();
  return { ...all, createEditorStore: () => (editor = all.createEditorStore()) };
});

function openEditor(serve: Serve, access: "EDIT" | "VIEW" = "EDIT", path = "/") {
  const opened = openCanvas(access);
  opened.tell({ type: "synced" });
  const asked: string[] = [];
  show(
    <EditorScreen session={opened.session} document={canvas} workspace={workspace} />,
    async (request, url) => {
      if (request.method !== "GET") {
        const body = await request.clone().text();
        asked.push(`${request.method} ${url.pathname.replace("/api/v1", "")} ${body}`.trim());
      }
      return (await serve(request, url)) ?? { items: [] };
    },
    path,
  );
  return { ...opened, asked };
}

const button = (name: string | RegExp) => screen.getByRole("button", { name });
const D = id(1);

test("a comment stays with its node, wherever that goes", () => {
  const { session, tell } = openCanvas();
  tell({ type: "synced" });
  const { node: lookup } = session.view;
  const nodeId = add(session, { x: 100, y: 100, rotation: 90 });
  const anchor = anchorAt({ x: 190, y: 110 }, lookup(nodeId) ?? null, lookup);
  expect(anchor).toEqual({ nodeId, x: 10, y: 10 });
  const place = { pageId: FIRST_PAGE, anchor };
  expect(placeOf(place, lookup)).toEqual({ x: 190, y: 110 });
  session.edit((doc) => updateNodes(doc, new Map([[nodeId, { x: 200, rotation: 0 }]])));
  expect(placeOf(place, lookup)).toEqual({ x: 210, y: 110 });
  session.edit((doc) => updateNodes(doc, new Map([[nodeId, { width: 4 }]])));
  expect(placeOf(place, lookup)).toEqual({ x: 204, y: 110 });
  session.edit((doc) => deleteNodes(doc, [nodeId]));
  expect(placeOf(place, lookup)).toBeNull();
  expect(anchorAt({ x: 1.4, y: 2 }, null, lookup)).toEqual({ x: 1, y: 2 });
});

const thread = (n: number, more: Partial<CanvasThread> = {}): CanvasThread => ({
  id: id(n),
  pageId: FIRST_PAGE,
  anchor: { x: 5, y: 5 },
  startedBy: GRACE,
  createdAt: `2026-12-26T10:0${n}:00Z`,
  comments: [
    { id: id(n + 50), authorId: GRACE, body: `Thread ${n}`, createdAt: "2026-12-26T10:00:00Z" },
  ],
  ...more,
});

test("comments: write, reply, resolve, and see what others do", async () => {
  let threads = [thread(2)];
  const { tell, asked } = openEditor((request, url) => {
    if (request.method === "GET" && url.pathname.endsWith("/comments")) {
      return { items: url.searchParams.get("resolved") === "true" ? [] : threads };
    }
    if (url.pathname.endsWith("/comments")) {
      threads = [...threads, thread(3, { startedBy: ADA })];
      return threads[1] ?? null;
    }
    return request.method === "GET" ? null : new Response(null, { status: 204 });
  }, "VIEW");
  await userEvent.click(button("Comments"));
  expect(await screen.findByText("Thread 2")).toBeTruthy();
  // Who can only look may resolve their own only.
  expect(screen.queryByRole("button", { name: "Resolve" })).toBeNull();

  act(() => editor.setState({ draft: { pageId: FIRST_PAGE, anchor: { x: 1, y: 2 } } }));
  await userEvent.type(screen.getByLabelText("Write a comment"), "  Hello{Enter}");
  await waitFor(() => expect(editor.getState().thread).toBe(id(3)));
  expect(screen.queryByLabelText("Write a comment")).toBeNull();
  await userEvent.type(await screen.findByLabelText("Reply"), "Me too{Enter}");
  await userEvent.click(button("Resolve"));
  await waitFor(() => expect(editor.getState().thread).toBeNull());
  expect(asked).toEqual([
    `POST /documents/${D}/comments {"pageId":"page-1","anchor":{"x":1,"y":2},"body":"Hello"}`,
    `POST /comments/${id(3)}/replies {"body":"Me too"}`,
    `PATCH /comments/${id(3)} {"resolved":true}`,
  ]);

  threads = [thread(4)];
  tell({ type: "comments" });
  expect(await screen.findByText("Thread 4")).toBeTruthy();
});

test("a comment that was not sent stays in the field", async () => {
  openEditor((request) => (request.method === "GET" ? null : problem(400, "INVALID_COMMENT")));
  act(() =>
    editor.setState({ panel: "comments", draft: { pageId: FIRST_PAGE, anchor: { x: 1, y: 2 } } }),
  );
  const field = screen.getByLabelText<HTMLTextAreaElement>("Write a comment");
  await userEvent.type(field, "Hello{Enter}");
  expect(await screen.findByText("Use 1 to 5,000 characters.")).toBeTruthy();
  expect(field.value).toBe("Hello");
});

test("sharing starts from what others changed in the meantime", async () => {
  const grant = (subjectId: string, role: string, subjectType = "USER") => ({
    subjectType,
    subjectId,
    role,
    grantedAt: "2026-12-26T10:00:00Z",
  });
  let grants = [grant(GRACE, "VIEWER")];
  const { asked } = openEditor((request, url) => {
    if (url.pathname.endsWith("/grants") && request.method === "GET") return { items: grants };
    if (url.pathname === `/api/v1/documents/${D}`) return canvas;
    if (url.pathname === "/api/v1/users") {
      return { items: [{ id: GRACE, displayName: "Grace Hopper", email: "g@example.com" }] };
    }
    return request.method === "GET" ? null : new Response(null, { status: 204 });
  });
  await userEvent.click(button("Share"));
  const role = await screen.findByLabelText("Access for Grace Hopper");
  grants = [...grants, grant(id(77), "EDITOR", "CHANNEL")];
  await userEvent.selectOptions(role, "Can edit");
  await waitFor(() => expect(asked).toHaveLength(1));
  expect(JSON.parse(asked[0]?.replace(/^.*?\{/, "{") ?? "")).toEqual({
    items: [
      { subjectType: "CHANNEL", subjectId: id(77), role: "EDITOR" },
      { subjectType: "USER", subjectId: GRACE, role: "EDITOR" },
    ],
  });
  expect(await screen.findByLabelText("Access for A channel that you cannot see")).toBeTruthy();
});

test("who may not share only sees who has access", async () => {
  openEditor((_, url) => {
    if (url.pathname === `/api/v1/documents/${D}`) return { ...canvas, canShare: false };
    return null;
  }, "VIEW");
  await userEvent.click(button("Share"));
  const everyone = await screen.findByLabelText<HTMLSelectElement>("Access for everyone");
  expect(everyone.disabled).toBe(true);
  expect(screen.queryByLabelText("Find people")).toBeNull();
});

const version = (n: number, name: string | null = null) => ({
  version: n,
  kind: name ? "NAMED" : "AUTO",
  name,
  editorIds: [ADA],
  sizeBytes: 1,
  createdAt: `2026-12-26T10:0${n}:00Z`,
});

test("a name of a version is replaced only when one says so", async () => {
  const versions = [version(2, "Launch")];
  const { asked } = openEditor((request, url) => {
    if (!url.pathname.endsWith("/versions")) return null;
    return request.method === "GET" ? { items: versions } : version(2);
  });
  await userEvent.click(button("Versions"));
  await userEvent.type(screen.getByLabelText("Name this version"), "Final{Enter}");
  expect(await screen.findByText(/Nothing changed since “Launch”/)).toBeTruthy();
  expect(asked).toEqual([]);
  await userEvent.click(button("Replace the name"));
  await waitFor(() => expect(asked).toEqual([`POST /documents/${D}/versions {"name":"Final"}`]));
});

test.each([
  ["names the canvas as it was first", null],
  ["leaves a name that is there already alone", "Launch"],
])("restoring %s", async (_, name) => {
  const old = new Y.Doc();
  const { session, asked } = openEditor((request, url) => {
    if (url.pathname.endsWith("/versions/1/state")) {
      return new Response(Uint8Array.from(Y.encodeStateAsUpdate(old)));
    }
    if (!url.pathname.endsWith("/versions")) return null;
    if (request.method !== "GET") return version(2);
    const all = [version(2, name), version(1)];
    return { items: url.searchParams.get("limit") === "1" ? all.slice(0, 1) : all };
  });
  const kept = add(session);
  replaceContent(old, session.doc);
  const later = add(session);

  await userEvent.click(button("Versions"));
  await userEvent.click(await screen.findByRole("button", { name: /10:01/ }));
  expect(await screen.findByText(/This is an older version/)).toBeTruthy();
  // The tools are for the canvas, not for this.
  expect(screen.queryByRole("toolbar", { name: "Tools" })).toBeNull();
  expect(await screen.findByRole("region", { name: "Pages" })).toBeTruthy();
  const restore = button("Restore this version") as HTMLButtonElement;
  await userEvent.click(restore);
  await waitFor(() => expect([...canvasRoots(session.doc).nodes.keys()]).toEqual([kept]));
  expect(asked).toEqual(name ? [] : [`POST /documents/${D}/versions {"name":"Before restore"}`]);
  expect(await screen.findByRole("toolbar", { name: "Tools" })).toBeTruthy();
  act(() => session.undo());
  expect(session.view.node(later)).toBeTruthy();
});

test("an export can be left alone, and downloaded when it is ready", async () => {
  let status = "REQUESTED";
  const { asked } = openEditor((request, url) => {
    if (request.method === "POST") return { exportId: id(8) };
    if (!url.pathname.startsWith("/api/v1/exports/")) return null;
    return {
      id: id(8),
      status,
      ...(status === "COMPLETED" && { download: { url: "#file", expiresAt: "" } }),
    };
  });
  await userEvent.click(button("Export"));
  await userEvent.selectOptions(screen.getByLabelText("Kind of file"), "PDF document");
  await userEvent.selectOptions(screen.getByLabelText("Size"), "200%");
  await userEvent.click(button("Export"));
  expect(await screen.findByText(/Your file is being made/)).toBeTruthy();
  expect(asked).toEqual([
    `POST /documents/${D}/exports {"format":"pdf","scale":2,"pageId":"page-1"}`,
  ]);
  await userEvent.click(button("Close"));
  status = "COMPLETED";
  await userEvent.click(button("Export"));
  expect(await screen.findByText("Your file is ready.", {}, { timeout: 4_000 })).toBeTruthy();
  const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
  await userEvent.click(button("Download"));
  await waitFor(() => expect(click).toHaveBeenCalledOnce());
});
