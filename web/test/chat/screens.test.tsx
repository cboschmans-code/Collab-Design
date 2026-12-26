import { QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { type ReactNode, useRef, useState } from "react";
import { MemoryRouter } from "react-router";
import { beforeEach, expect, test, vi } from "vitest";
import { createApiClients } from "@collab/api-client";
import { Sidebar } from "@/features/chat";
import { MentionField, type MentionValue } from "@/features/chat/messages/MentionField";
import { MessageText } from "@/features/chat/messages/MessageText";
import { encodeMentions } from "@/features/chat/model/mentions";
import { ApiContext } from "@/shared/api";
import { AuthSession, SessionContext } from "@/shared/auth";
import { type ChatSocket, SocketContext } from "@/shared/realtime";
import { ADA, channel, GRACE, id, queryClient } from "./samples";

const user = (userId: string, displayName: string) => ({
  id: userId,
  displayName,
  email: `${displayName}@example.com`,
  timezone: "UTC",
  active: true,
});
const people = [user(ADA, "Ada Lovelace"), user(GRACE, "Grace Hopper")];
const requests: string[] = [];
let channels = [channel()];

function serve(request: Request): Promise<Response> {
  const url = new URL(request.url);
  requests.push(url.pathname + url.search);
  if (url.pathname.endsWith("/members")) {
    const query = (url.searchParams.get("query") ?? "").toLowerCase();
    const items = people
      .filter((it) => it.displayName.toLowerCase().includes(query))
      .map((it) => ({ user: it, role: "MEMBER", joinedAt: "" }));
    return Promise.resolve(Response.json({ items }));
  }
  if (url.pathname === "/api/v1/users") {
    const ids = url.searchParams.getAll("ids");
    return Promise.resolve(Response.json({ items: people.filter((it) => ids.includes(it.id)) }));
  }
  if (url.pathname.endsWith("/channels")) {
    return Promise.resolve(Response.json({ items: channels }));
  }
  return Promise.resolve(Response.json({ items: [] }));
}

function show(children: ReactNode) {
  const session = new AuthSession({ baseUrl: "/", onSignedOut: vi.fn() });
  session.store.setState({
    session: { token: "t", expiresAt: Date.now() + 1e6, user: people[0] as (typeof people)[0] },
  });
  const socket = { send: vi.fn(), watch: () => () => undefined, on: () => () => undefined };
  const api = createApiClients({ baseUrl: "http://localhost", fetch: serve });
  return render(
    <MemoryRouter>
      <SessionContext value={session}>
        <ApiContext value={api}>
          <SocketContext value={socket as unknown as ChatSocket}>
            <QueryClientProvider client={queryClient()}>{children}</QueryClientProvider>
          </SocketContext>
        </ApiContext>
      </SessionContext>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  requests.length = 0;
  channels = [channel()];
});

test("shows Markdown, but nothing that can run or call home", async () => {
  const text = [
    "**bold** <img src=x onerror=alert(1)> <script>alert(1)</script>",
    "[bad](javascript:alert(1)) [good](https://example.com) ![pixel](https://evil.example/p.png)",
    `\`<@${GRACE}>\` <@${GRACE}> @channel me@here.example`,
  ].join("\n\n");
  const { container } = show(<MessageText text={text} />);

  expect(await screen.findByText("@Grace Hopper")).toBeTruthy();
  expect(container.querySelector("strong")?.textContent).toBe("bold");
  expect(container.querySelector("img, script")).toBeNull();
  const links = [...container.querySelectorAll("a")].map((it) => it.getAttribute("href"));
  expect(links).toContain("https://example.com");
  expect(links).toContain("https://evil.example/p.png");
  expect(links.filter((it) => it?.startsWith("javascript"))).toEqual([]);
  expect(container.querySelector("code")?.textContent).toBe(`<@${GRACE}>`);
  expect(screen.getByText("@channel").tagName).toBe("SPAN");
});

test("offers people after an @, and sends their id", async () => {
  const send = vi.fn();
  function Field() {
    const ref = useRef<HTMLTextAreaElement>(null);
    const [value, setValue] = useState<MentionValue>({ text: "", mentions: new Map() });
    return (
      <MentionField
        ref={ref}
        value={value}
        onChange={setValue}
        onSubmit={() => send(encodeMentions(value.text, value.mentions))}
        label="Message"
        workspaceId={id(1)}
      />
    );
  }
  show(<Field />);
  const keyboard = userEvent.setup();
  const field = screen.getByLabelText("Message");
  await keyboard.type(field, "hi @gra");
  await screen.findByRole("option", { name: "Grace Hopper" });
  await vi.waitFor(() => expect(screen.getAllByRole("option")).toHaveLength(1));
  await keyboard.keyboard("{Enter}");
  expect((field as HTMLTextAreaElement).value).toBe("hi @Grace Hopper ");
  expect(send).not.toHaveBeenCalled();
  await keyboard.type(field, "and{Shift>}{Enter}{/Shift}bye{Enter}");
  expect(send).toHaveBeenCalledWith(`hi <@${GRACE}> and\nbye`);
});

test("lists channels and people with what is unread, and asks for names once", async () => {
  const membership = { role: "MEMBER" as const, muted: false, unreadCount: 3, mentionCount: 0 };
  channels = [
    channel({ membership }),
    channel({ id: id(20), name: "old", archived: true }),
    channel({ id: id(21), kind: "DM", name: null, dmUserIds: [ADA, GRACE], membership }),
    channel({ id: id(22), kind: "DM", name: null, dmUserIds: [ADA] }),
    channel({ id: id(23), name: "noisy", membership: { ...membership, muted: true } }),
  ];
  show(
    <Sidebar
      workspace={{ id: id(1), name: "Acme", slug: "acme", role: "GUEST", legalHold: false }}
    />,
  );
  const dm = await screen.findByRole("link", { name: /Grace Hopper/ });
  expect(within(dm).getByText("3")).toBeTruthy(); // every message in a DM counts
  const general = screen.getByRole("link", { name: /general/ });
  expect(within(general).queryByText("3")).toBeNull();
  expect(within(general).getByText("3 unread")).toBeTruthy();
  expect(general.className).toContain("font-semibold");
  const noisy = screen.getByRole("link", { name: /noisy/ });
  expect(within(noisy).getByLabelText("muted")).toBeTruthy();
  expect(noisy.className).not.toContain("font-semibold");
  expect(screen.queryByText("old")).toBeNull();
  expect(screen.getByText("Ada Lovelace (you)")).toBeTruthy();
  expect(screen.queryByLabelText("Add a channel")).toBeNull(); // guests cannot
  expect(requests.filter((it) => it.startsWith("/api/v1/users"))).toHaveLength(1);
});
