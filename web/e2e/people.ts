import {
  type Browser,
  type BrowserContext,
  type BrowserContextOptions,
  expect,
  type Page,
  type WebSocketRoute,
} from "@playwright/test";

/** Users of the dev realm. Their password is their name. */
export type Person = "ada" | "grace";

/** Signs in through Keycloak, in a browser of their own. */
export async function signIn(
  browser: Browser,
  person: Person,
  path = "/?choose",
  options: BrowserContextOptions = {},
): Promise<Page> {
  const context = await browser.newContext({
    permissions: ["clipboard-write", "clipboard-read"],
    ...options,
  });
  const page = await context.newPage();
  await page.goto(path);
  await page.getByLabel(/username/i).fill(person);
  await page.getByLabel("Password", { exact: true }).fill(person);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => url.port !== "8180" && !url.pathname.startsWith("/api"));
  return page;
}

let count = 0;
export const unique = (name: string) =>
  `${name}-${Date.now().toString(36)}${process.pid}${++count}`;

export async function createWorkspace(page: Page, name: string): Promise<void> {
  await page.getByRole("button", { name: "Create a workspace" }).click();
  await page.getByLabel("Name").fill(name);
  await expect(page.getByLabel("Address")).toHaveValue(name);
  await page.getByRole("button", { name: "Create", exact: true }).click();
  await page.waitForURL(`**/w/${name}`);
}

export async function invite(page: Page, workspace: string, email: string, guest = false) {
  await page.getByRole("button", { name: workspace }).click();
  await page.getByRole("menuitem", { name: "Invite people" }).click();
  await page.getByLabel("Email addresses").fill(email);
  if (guest) await page.getByLabel("As").selectOption("GUEST");
  await page.getByRole("button", { name: "Invite", exact: true }).click();
  await expect(page.getByRole("status").filter({ hasText: /added/ })).toBeVisible();
}

export async function createChannel(page: Page, name: string, people: string[] = [], priv = false) {
  await page.getByRole("button", { name: "Add a channel" }).click();
  await page.getByRole("menuitem", { name: "Create a channel" }).click();
  await page.getByLabel("Name", { exact: true }).fill(name);
  if (priv) await page.getByRole("checkbox", { name: /Private/ }).check();
  for (const it of people) {
    await page.getByLabel("Find people").fill(it);
    await page.getByRole("button", { name: new RegExp(it, "i") }).click();
  }
  await page.getByRole("button", { name: "Create", exact: true }).click();
  await expect(page.getByRole("heading", { name })).toBeVisible();
}

export async function say(page: Page, text: string, label = /^Message /) {
  await page.getByRole("textbox", { name: label }).fill(text);
  await page.keyboard.press("Enter");
}

export const messageOf = (page: Page, text: string) =>
  page.getByRole("article").filter({ hasText: text });

export const closeAll = (...contexts: BrowserContext[]) =>
  Promise.all(contexts.map((it) => it.close()));

/** Ada and Grace in a new workspace with one channel, which both have open. */
export async function together(ada: Page, grace: Page) {
  const workspace = unique("acme");
  await createWorkspace(ada, workspace);
  await invite(ada, workspace, "grace@example.com");
  await createChannel(ada, "design", ["Grace"]);
  await grace.goto(new URL(ada.url()).pathname);
  await expect(grace.getByRole("heading", { name: "design" })).toBeVisible();
  return workspace;
}

/** Playwright's own offline mode leaves sockets that are open alone. */
export async function breakable(page: Page, path: RegExp) {
  const open = new Set<WebSocketRoute>();
  let isCut = false;
  await page.routeWebSocket(path, async (socket) => {
    if (isCut) return socket.close({ code: 1012 });
    open.add(socket);
    socket.connectToServer();
  });
  return {
    async cut() {
      isCut = true;
      await Promise.all([...open].map((it) => it.close({ code: 1012 })));
      open.clear();
    },
    restore() {
      isCut = false;
    },
  };
}

/** What this page tells the collector, all together. */
export function reportsOf(page: Page): () => string {
  const reports: string[] = [];
  page.on("requestfinished", (it) => {
    if (it.url().includes("/otel/")) reports.push(it.postData() ?? "");
  });
  return () => reports.join("\n");
}
