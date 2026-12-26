import { addPage, FIRST_PAGE } from "@collab/canvas-model";
import { act, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useLocation } from "react-router";
import { expect, test, vi } from "vitest";
import { EditorScreen } from "@/features/canvas/EditorScreen";
import { show } from "../app";
import { ADA, id } from "../chat/samples";
import { add, canvas, openCanvas, workspace } from "./canvas";

// There is no WebGL here, so the canvas itself stays empty.
vi.mock("@/features/canvas/scene/CanvasStage", () => ({
  CanvasStage: { open: () => new Promise(() => undefined) },
}));

const thread = {
  id: id(7),
  pageId: FIRST_PAGE,
  anchor: { x: 1, y: 1 },
  startedBy: ADA,
  createdAt: "2026-12-26T10:00:00Z",
  comments: [{ id: id(9), authorId: ADA, body: "Hi", createdAt: "2026-12-26T10:00:00Z" }],
};

function Address() {
  return <output>{useLocation().search}</output>;
}

function open(query: (page: string, node: string) => string, isReady = true) {
  const opened = openCanvas();
  opened.tell({ type: "synced" });
  const second = opened.session.edit((doc) => addPage(doc, "Page 2")) ?? "";
  const node = add(opened.session, { pageId: second });
  if (!isReady) opened.session.state.setState({ ready: false });
  show(
    <>
      <EditorScreen session={opened.session} document={canvas} workspace={workspace} />
      <Address />
    </>,
    (_, url) => ({
      items: url.pathname.endsWith("/comments") && url.search.includes("false") ? [thread] : [],
    }),
    `/${query(second, node)}`,
  );
  const current = () => screen.getByRole("button", { current: "page" }).textContent;
  const address = () => screen.getByText(/^\?/).textContent;
  return { ...opened, second, node, current, address };
}

test("opens the page of the address, and keeps the address right afterwards", async () => {
  const { current, address, second } = open((page) => `?page=${page}`);
  expect(current()).toBe("Page 2");
  await userEvent.click(screen.getByRole("button", { name: "Page 1" }));
  await waitFor(() => expect(address()).toBe(`?page=${FIRST_PAGE}`));
  expect(current()).toBe("Page 1");
  await userEvent.click(screen.getByRole("button", { name: "Page 2" }));
  await waitFor(() => expect(address()).toBe(`?page=${second}`));
  expect(current()).toBe("Page 2");
});

test("a link to a node opens its page and selects it", async () => {
  const { current, address } = open((_, node) => `?node=${node}`);
  expect(current()).toBe("Page 2");
  expect(screen.getByLabelText<HTMLInputElement>("Width").value).toBe("100");
  await userEvent.click(screen.getByRole("button", { name: "Page 1" }));
  await waitFor(() => expect(address()).toBe(`?page=${FIRST_PAGE}`));
});

test("a link to a node waits until the node is here, and gives up when it is gone", async () => {
  const { session } = open(() => "?node=gone", false);
  expect(screen.queryByRole("button", { current: "page" })).toBeNull();
  act(() => session.state.setState({ ready: true }));
  expect(screen.getByRole("button", { current: "page" }).textContent).toBe("Page 1");
});

test("the address follows the comments that are open", async () => {
  const { address } = open((page) => `?page=${page}`);
  await userEvent.click(screen.getByRole("button", { name: "Comments" }));
  const thread = await screen.findByRole("article", { name: "Thread" });
  await userEvent.click(within(thread).getByRole("button", { name: "Reply" }));
  await waitFor(() => expect(address()).toContain(`comment=${id(7)}`));
  await userEvent.click(within(thread).getByRole("button", { name: "Close" }));
  await waitFor(() => expect(address()).not.toContain("comment"));
});

test("a link to a comment that is gone says so", async () => {
  const { address } = open((page) => `?page=${page}&comment=${id(8)}`);
  expect(await screen.findByText("This comment does not exist any more.")).toBeTruthy();
  await waitFor(() => expect(address()).not.toContain("comment"));
});
