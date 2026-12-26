import { addPage, FIRST_PAGE } from "@collab/canvas-model";
import { act, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useLocation } from "react-router";
import { expect, test, vi } from "vitest";
import { EditorScreen } from "@/features/canvas/EditorScreen";
import { show } from "../app";
import { ADA, id } from "../chat/samples";
import { add, openCanvas } from "./canvas";

// There is no WebGL here, so the canvas itself stays empty.
vi.mock("@/features/canvas/scene/CanvasStage", () => ({
  CanvasStage: { open: () => new Promise(() => undefined) },
}));

const workspace = {
  id: id(1),
  name: "Acme",
  slug: "acme",
  role: "MEMBER" as const,
  legalHold: false,
};
const document = {
  id: id(1),
  workspaceId: id(1),
  title: "Plan",
  ownerId: ADA,
  myAccess: "EDIT" as const,
  canShare: true,
  canManage: true,
  collaborationEnabled: false,
  snapshotVersion: 1,
  sizeBytes: 1,
  lastEditedAt: "2026-12-26T10:00:00Z",
};

function Address() {
  return <output>{useLocation().search}</output>;
}

function open(query: (page: string, node: string) => string, isReady = true) {
  const canvas = openCanvas();
  canvas.tell({ type: "synced" });
  const second = canvas.session.edit((doc) => addPage(doc, "Page 2")) ?? "";
  const node = add(canvas.session, { pageId: second });
  if (!isReady) canvas.session.state.setState({ ready: false });
  show(
    <>
      <EditorScreen session={canvas.session} document={document} workspace={workspace} />
      <Address />
    </>,
    () => ({ items: [] }),
    `/${query(second, node)}`,
  );
  const current = () => screen.getByRole("button", { current: "page" }).textContent;
  const address = () => screen.getByText(/^\?/).textContent;
  return { ...canvas, second, node, current, address };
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
