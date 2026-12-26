import type { AuditEntry, Member } from "@collab/api-client";
import { cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import { expect, test, vi } from "vitest";
import { AdminScreen } from "@/features/admin";
import { ACTIONS, auditText } from "@/features/admin/auditText";
import { SearchPalette } from "@/features/search";
import { Snippet } from "@/features/search/Snippet";
import { SettingsScreen } from "@/features/settings";
import { WorkspacePicker } from "@/features/workspaces";
import { deviceName } from "@/features/settings/deviceName";
import { problem, type Serve, show } from "./app";
import { ADA, channel, GRACE, id } from "./chat/samples";

const workspace = {
  id: id(1),
  name: "Acme",
  slug: "acme",
  role: "OWNER" as const,
  legalHold: false,
};
const person = (userId: string, displayName: string) => ({
  id: userId,
  displayName,
  email: `${displayName.split(" ")[0]?.toLowerCase()}@example.com`,
  timezone: "UTC",
  active: true,
});
const settings = (
  <Routes>
    <Route path="/settings/*" element={<SettingsScreen />} />
  </Routes>
);
const people = [person(ADA, "Ada Lovelace"), person(GRACE, "Grace Hopper")];

test("marks what matched, and shows everything else as text", () => {
  const text = "a <mark>b</mark> <img src=x onerror=alert(1)> <mark>c</mark></mark>d <mark>e";
  const { container } = render(<Snippet text={text} />);
  expect([...container.querySelectorAll("mark")].map((it) => it.textContent)).toEqual([
    "b",
    "c",
    "e",
  ]);
  expect(container.querySelector("img")).toBeNull();
  expect(container.textContent).toBe("a b <img src=x onerror=alert(1)> c</mark>d e");
});

test("the palette finds channels at once, and asks the server when typing stops", async () => {
  const searches: string[] = [];
  const serve: Serve = (_, url) => {
    if (url.pathname.endsWith("/channels")) {
      return { items: [channel({ name: "general" }), channel({ id: id(20), name: "garden" })] };
    }
    if (url.pathname.endsWith("/search")) {
      searches.push(url.searchParams.get("q") ?? "");
      const hit = { kind: "MESSAGE", id: id(30), containerId: id(20), title: "", authorId: GRACE };
      return {
        items: [{ ...hit, snippet: "in the <mark>garden</mark>", createdAt: "2026-01-02" }],
      };
    }
    return url.pathname === "/api/v1/users" ? { items: people } : channel({ name: "garden" });
  };
  const onClose = vi.fn();
  show(<SearchPalette workspace={workspace} open onClose={onClose} />, serve);
  const field = screen.getByRole("combobox");
  expect(await screen.findAllByRole("option")).toHaveLength(2);
  await userEvent.type(field, "garden");
  expect(screen.getByRole("option", { selected: true }).textContent).toBe("garden");
  expect(await screen.findByRole("option", { name: /in the garden/ })).toBeTruthy();
  expect(searches).toEqual(["garden"]);
  await userEvent.keyboard("{ArrowUp}");
  expect(screen.getByRole("option", { selected: true }).textContent).toContain("All results");
  await userEvent.keyboard("{Enter}");
  expect(onClose).toHaveBeenCalled();
});

test("an owner sees why the last owner cannot step down", async () => {
  let changes = 0;
  const serve: Serve = (request, url) => {
    if (url.pathname === "/api/v1/workspaces") return { items: [workspace] };
    if (url.pathname === "/api/v1/users") return { items: people };
    if (request.method === "PATCH") {
      changes++;
      return url.pathname.endsWith(ADA) ? problem(409, "LAST_OWNER") : null;
    }
    const items: Member[] = people.map((user, index) => ({
      user,
      role: index === 0 ? "OWNER" : changes > 1 ? "ADMIN" : "MEMBER",
      joinedAt: "",
    }));
    return { items };
  };
  show(
    <Routes>
      <Route path="/w/:slug/admin/*" element={<AdminScreen />} />
    </Routes>,
    serve,
    "/w/acme/admin",
  );
  const mine = await screen.findByLabelText<HTMLSelectElement>("Role of Ada Lovelace");
  await userEvent.selectOptions(mine, "MEMBER");
  expect((await screen.findByRole("alert")).textContent).toBe("Make someone else an owner first.");
  expect(mine.value).toBe("OWNER");
  const other = screen.getByLabelText<HTMLSelectElement>("Role of Grace Hopper");
  await userEvent.selectOptions(other, "ADMIN");
  await waitFor(() => expect(other.value).toBe("ADMIN"));
});

test("admins cannot touch owners, and members get no admin page", async () => {
  let role = "ADMIN";
  const serve: Serve = (_, url) => {
    if (url.pathname === "/api/v1/workspaces") return { items: [{ ...workspace, role }] };
    if (url.pathname === "/api/v1/users") return { items: people };
    return { items: [{ user: people[1], role: "OWNER", joinedAt: "" }] };
  };
  const routes = (
    <Routes>
      <Route path="/w/:slug/admin/*" element={<AdminScreen />} />
    </Routes>
  );
  show(routes, serve, "/w/acme/admin/members");
  const row = within(await screen.findByRole("listitem"));
  expect(row.getByLabelText<HTMLSelectElement>("Role of Grace Hopper").disabled).toBe(true);
  expect(row.getByRole<HTMLButtonElement>("button", { name: "Remove" }).disabled).toBe(true);
  expect(screen.queryByRole("link", { name: "Legal hold" })).toBeNull();
  role = "MEMBER";
  show(routes, serve, "/w/acme/admin/members");
  expect(await screen.findByText("Only for admins of this workspace")).toBeTruthy();
});

test("an owner deletes a workspace by typing its name, and restores it", async () => {
  let state = "there";
  let legalHold = true;
  const serve: Serve = (request, url) => {
    if (request.method === "DELETE") state = "deleted";
    if (url.pathname.endsWith("/restore")) state = "there";
    if (request.method !== "GET") return null;
    if (url.pathname === "/api/v1/workspaces/deleted") {
      const deleted = { ...workspace, deletedBy: "Grace Hopper" };
      const times = { deletedAt: "2026-12-01T12:00:00Z", restorableUntil: "2026-12-31T12:00:00Z" };
      return { items: state === "deleted" ? [{ ...deleted, ...times }] : [] };
    }
    return { items: state === "there" ? [{ ...workspace, legalHold }] : [] };
  };
  const routes = (
    <Routes>
      <Route path="/" element={<WorkspacePicker />} />
      <Route path="/w/:slug/admin/*" element={<AdminScreen />} />
    </Routes>
  );
  show(routes, serve, "/w/acme/admin/general");
  expect(await screen.findByText(/not possible during a legal hold/)).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Delete workspace" })).toBeNull();
  cleanup();

  legalHold = false;
  show(routes, serve, "/w/acme/admin/general");
  await userEvent.click(await screen.findByRole("button", { name: "Delete workspace" }));
  const confirm = screen.getByRole<HTMLButtonElement>("button", { name: "Delete" });
  await userEvent.type(screen.getByLabelText(/to confirm/), "Acm");
  expect(confirm.disabled).toBe(true);
  await userEvent.type(screen.getByLabelText(/to confirm/), "e");
  await userEvent.click(confirm);

  expect(await screen.findByText(/Deleted by Grace Hopper. Erased after/)).toBeTruthy();
  expect(screen.queryByRole("link", { name: "Acme" })).toBeNull();
  await userEvent.click(screen.getByRole("button", { name: "Restore Acme" }));
  expect(await screen.findByRole("link", { name: "Acme" })).toBeTruthy();
  await waitFor(() => expect(screen.queryByText("Deleted workspaces")).toBeNull());
});

test("says in words what is in the audit log", () => {
  const entry = (action: string, details: Record<string, string> = {}): AuditEntry => ({
    id: id(1),
    action,
    details,
    createdAt: "",
  });
  expect(auditText(entry("ROLE_CHANGED", { from: "MEMBER", to: "ADMIN" }), "Grace")).toBe(
    "made Grace admin instead of member",
  );
  expect(auditText(entry("MEMBER_ADDED", { role: "GUEST" }), "Grace")).toBe("added Grace as guest");
  expect(auditText(entry("SOMETHING_NEW", { x: "1" }), "")).toBe("SOMETHING_NEW, x: 1");
  for (const action of Object.keys(ACTIONS)) {
    expect(auditText(entry(action, { from: "MEMBER", to: "ADMIN" }), "Grace")).not.toContain("_");
  }
});

test("saves a profile, and takes the new name everywhere", async () => {
  const saved: unknown[] = [];
  const serve: Serve = async (request) => {
    if (request.method !== "PATCH") return { items: people };
    saved.push(await request.json());
    return null;
  };
  const { session } = show(settings, serve, "/settings");
  const name = await screen.findByLabelText("Name");
  const save = screen.getByRole<HTMLButtonElement>("button", { name: "Save" });
  expect(save.disabled).toBe(true);
  await userEvent.clear(name);
  expect(save.disabled).toBe(true);
  await userEvent.type(name, " Ada King ");
  await userEvent.click(save);
  expect(await screen.findByText("Saved")).toBeTruthy();
  expect(saved).toEqual([{ displayName: "Ada King", timezone: "UTC" }]);
  expect(session.refresh).toHaveBeenCalled();
});

test("keeps quiet hours only while they are on", async () => {
  const saved: unknown[] = [];
  const serve: Serve = async (request) => {
    if (request.method === "PUT") {
      saved.push(await request.json());
      return null;
    }
    return { pushEnabled: true, quietFrom: "22:00", quietTo: "07:00" };
  };
  show(settings, serve, "/settings/notifications");
  expect(await screen.findByLabelText<HTMLInputElement>("From")).toHaveProperty("value", "22:00");
  const save = screen.getByRole("button", { name: "Save" });
  await userEvent.click(save);
  await userEvent.click(screen.getByLabelText(/Quiet hours/));
  await userEvent.click(save);
  await waitFor(() =>
    expect(saved).toEqual([
      { pushEnabled: true, quietFrom: "22:00", quietTo: "07:00" },
      { pushEnabled: true },
    ]),
  );
});

test("recognises browsers and devices", () => {
  const chrome = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML) Chrome/143.0 Safari/5";
  expect(deviceName(chrome)).toBe("Chrome on Linux");
  expect(deviceName(`${chrome} Edg/143.0`)).toBe("Edge on Linux");
  expect(deviceName("Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) Safari/604.1")).toBe(
    "Safari on iPhone",
  );
  expect(deviceName("curl/8")).toBe("Unknown device");
  expect(deviceName(null)).toBe("Unknown device");
});

test("an admin turns working together on, after a warning", async () => {
  let isOn = false;
  const serve: Serve = async (request, url) => {
    if (url.pathname === "/api/v1/workspaces") return { items: [{ ...workspace, role: "ADMIN" }] };
    if (request.method === "PUT") {
      isOn = ((await request.json()) as { collaborationEnabled: boolean }).collaborationEnabled;
      return null;
    }
    return { collaborationEnabled: isOn };
  };
  show(
    <Routes>
      <Route path="/w/:slug/admin/*" element={<AdminScreen />} />
    </Routes>,
    serve,
    "/w/acme/admin/canvas",
  );
  await userEvent.click(await screen.findByRole("button", { name: "Turn working together on" }));
  expect(screen.getByText(/Canvases that are open now reload/)).toBeTruthy();
  expect(isOn).toBe(false);
  await userEvent.click(screen.getByRole("button", { name: "Turn on" }));
  expect(await screen.findByText("People can work on a canvas together.")).toBeTruthy();
  expect(isOn).toBe(true);
});
