import { cleanup, render, screen } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, expect, test } from "vitest";
import { routes } from "@/app/routes";

afterEach(cleanup);

test.each([
  ["/", "Choose a workspace"],
  ["/w/acme/c/42", "Channel"],
  ["/w/acme/canvas/42", "Canvas editor"],
  ["/w/acme/admin/members", "Workspace admin"],
  ["/nope", "Page not found"],
])("%s shows %s", async (path, title) => {
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: [path] })} />);

  expect((await screen.findByRole("heading", { level: 1 })).textContent).toBe(title);
});
