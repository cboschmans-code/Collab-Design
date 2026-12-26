import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import { expect, test } from "vitest";
import { CanvasBrowser } from "@/features/canvas";
import { problem, type Serve, show } from "../app";
import { ADA, GRACE, id } from "../chat/samples";

const workspace = { id: id(1), name: "Acme", slug: "acme", role: "MEMBER", legalHold: false };
const canvas = (n: number, title: string, ownerId = ADA) => ({
  id: id(n),
  title,
  ownerId,
  lastEditedAt: "2026-12-26T10:00:00Z",
  hasThumbnail: false,
});
const routes = (
  <Routes>
    <Route path="/w/:slug/canvas" element={<CanvasBrowser />} />
    <Route path="/w/:slug/canvas/:id" element={<p>The editor</p>} />
  </Routes>
);

test("lists canvases, and renames and deletes only what one may", async () => {
  const asked: string[] = [];
  const serve: Serve = async (request, url) => {
    if (url.pathname === "/api/v1/workspaces") return { items: [workspace] };
    if (url.pathname === "/api/v1/users") return { items: [] };
    if (request.method !== "GET") {
      asked.push(`${request.method} ${url.pathname} ${await request.text()}`);
      return null;
    }
    return { items: [canvas(2, "Mine"), canvas(3, "Theirs", GRACE)] };
  };
  show(routes, serve, "/w/acme/canvas");
  expect(await screen.findByRole("link", { name: "Mine" })).toBeTruthy();
  await userEvent.click(screen.getByRole("button", { name: "More about Theirs" }));
  expect(screen.queryByRole("menuitem", { name: "Delete" })).toBeNull();
  await userEvent.click(screen.getByRole("menuitem", { name: "Rename" }));
  const dialog = within(screen.getByRole("dialog"));
  await userEvent.clear(dialog.getByLabelText("Name"));
  await userEvent.type(dialog.getByLabelText("Name"), " New name ");
  await userEvent.click(dialog.getByRole("button", { name: "Rename" }));
  await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  await userEvent.click(screen.getByRole("button", { name: "More about Mine" }));
  await userEvent.click(screen.getByRole("menuitem", { name: "Delete" }));
  await userEvent.click(screen.getByRole("button", { name: "Delete" }));
  await waitFor(() => expect(asked).toHaveLength(2));
  expect(asked).toEqual([
    `PATCH /api/v1/documents/${id(3)} {"title":"New name"}`,
    `DELETE /api/v1/documents/${id(2)} `,
  ]);
});

test("a new canvas opens at once, and a bad name is explained", async () => {
  let refusals = 1;
  const serve: Serve = (request, url) => {
    if (url.pathname === "/api/v1/workspaces") return { items: [workspace] };
    if (request.method !== "POST") return { items: [] };
    return refusals-- > 0 ? problem(403, "NOT_PERMITTED") : canvas(9, "Plan");
  };
  show(routes, serve, "/w/acme/canvas");
  expect(await screen.findByText("There are no canvases here yet.")).toBeTruthy();
  await userEvent.click(screen.getByRole("button", { name: "New canvas" }));
  await userEvent.type(screen.getByLabelText("Name"), "Plan");
  await userEvent.click(screen.getByRole("button", { name: "Create" }));
  expect(await screen.findByText("You are not allowed to do this.")).toBeTruthy();
  await userEvent.click(screen.getByRole("button", { name: "Create" }));
  expect(await screen.findByText("The editor")).toBeTruthy();
});

test("guests cannot make canvases", async () => {
  const serve: Serve = (_, url) =>
    url.pathname === "/api/v1/workspaces"
      ? { items: [{ ...workspace, role: "GUEST" }] }
      : { items: [canvas(2, "Shared", GRACE)] };
  show(routes, serve, "/w/acme/canvas");
  await userEvent.click(await screen.findByRole("button", { name: "More about Shared" }));
  expect(screen.queryByRole("menuitem", { name: "Duplicate" })).toBeNull();
  await userEvent.keyboard("{Escape}");
  expect(screen.queryByRole("button", { name: "New canvas" })).toBeNull();
});
