import { expect, type Page, test } from "@playwright/test";
import { createChannel, createWorkspace, messageOf, say, signIn, together, unique } from "./people";

async function authorization(page: Page) {
  return page.evaluate(async () => {
    const answer = await fetch("/api/v1/auth/refresh", {
      method: "POST",
      headers: { "X-Requested-With": "collab" },
    });
    return `Bearer ${((await answer.json()) as { accessToken: string }).accessToken}`;
  });
}

test("two people chat live", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const problems: string[] = [];
  for (const page of [ada, grace]) {
    page.on("pageerror", (error) => problems.push(error.message));
    page.on("console", (it) => it.type() === "error" && problems.push(it.text()));
  }
  await together(ada, grace);

  await test.step("shows who is online", async () => {
    await ada.getByRole("button", { name: /Details/ }).click();
    const dialog = ada.getByRole("dialog");
    await expect(dialog.getByText("Grace Hopper")).toBeVisible();
    await expect(dialog.getByRole("img", { name: "online" })).toHaveCount(2);
    await ada.keyboard.press("Escape");
  });

  await test.step("messages, mentions and typing", async () => {
    const field = ada.getByRole("textbox", { name: "Message #design" });
    await field.pressSequentially("**Hello** @gra");
    await expect(grace.getByText("Ada Lovelace is typing…")).toBeVisible();
    await expect(ada.getByRole("option", { name: "Grace Hopper" })).toBeVisible();
    await field.press("Enter");
    await field.press("Enter");
    const received = messageOf(grace, "Hello");
    await expect(received).toContainText("@Grace Hopper");
    await expect(received.locator("strong")).toHaveText("Hello");
    await expect(messageOf(ada, "Hello")).toHaveCount(1);
  });

  await test.step("reactions", async () => {
    await messageOf(grace, "Hello").hover();
    await messageOf(grace, "Hello").getByRole("button", { name: "Add a reaction" }).click();
    await grace.getByRole("button", { name: "🎉" }).click();
    const reaction = messageOf(ada, "Hello").getByRole("button", { name: /🎉/ });
    await expect(reaction).toHaveAttribute("aria-pressed", "false");
    await reaction.click();
    await expect(messageOf(grace, "Hello").getByRole("button", { name: /🎉/ })).toHaveText("🎉 2");
  });

  await test.step("threads", async () => {
    await messageOf(grace, "Hello").hover();
    await messageOf(grace, "Hello").getByRole("button", { name: "Reply in thread" }).click();
    await say(grace, "In a thread", /^Reply$/);
    await messageOf(ada, "Hello")
      .getByRole("button", { name: /1 reply/ })
      .click();
    const thread = ada.getByRole("complementary", { name: "Thread" });
    await expect(thread.getByText("In a thread")).toBeVisible();
    await say(ada, "Me too", /^Reply$/);
    await expect(
      grace.getByRole("complementary", { name: "Thread" }).getByText("Me too"),
    ).toBeVisible();
    await ada.getByRole("button", { name: "Close thread" }).click();
    await expect(messageOf(ada, "In a thread")).toHaveCount(0);
  });

  await test.step("edit and delete", async () => {
    await say(ada, "Frist");
    await messageOf(ada, "Frist").hover();
    await messageOf(ada, "Frist").getByRole("button", { name: "Edit" }).click();
    await ada.getByLabel("Edit message").fill("First");
    await ada.keyboard.press("Enter");
    await expect(messageOf(grace, "First")).toContainText("(edited)");
    await messageOf(ada, "First").hover();
    await messageOf(ada, "First").getByRole("button", { name: "Delete" }).click();
    await ada.getByRole("dialog").getByRole("button", { name: "Delete" }).click();
    await expect(messageOf(grace, "This message was deleted")).toBeVisible();
    await expect(messageOf(grace, "First")).toHaveCount(0);
  });

  expect(problems).toEqual([]);
});

test("a lost connection loses no messages", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  await together(ada, grace);
  await say(ada, "before");
  await expect(messageOf(grace, "before")).toBeVisible();

  // Playwright cannot cut an open socket, so this one goes the hard way: without a page.
  await grace.context().setOffline(true);
  await grace.evaluate(() => window.dispatchEvent(new Event("blur")));
  await say(grace, "written offline");
  await say(ada, "missed");
  await expect(messageOf(ada, "missed")).toBeVisible();
  await grace.context().setOffline(false);
  await grace.reload();

  await expect(messageOf(grace, "missed")).toHaveCount(1);
  await expect(messageOf(grace, "written offline")).toHaveCount(1);
  await expect(messageOf(ada, "written offline")).toHaveCount(1);
});

test("unread, direct messages, joining and private channels", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const workspace = await together(ada, grace);

  await test.step("a public channel can be found and joined", async () => {
    await createChannel(ada, "random");
    await grace.getByRole("button", { name: "Add a channel" }).click();
    await grace.getByRole("menuitem", { name: "Browse channels" }).click();
    await grace.getByRole("link", { name: /random/ }).click();
    await grace.getByRole("button", { name: "Join" }).click();
    await expect(grace.getByRole("textbox", { name: "Message #random" })).toBeVisible();
    await expect(grace.getByRole("link", { name: /random/ })).toBeVisible();
  });

  await test.step("a direct message shows as unread until it is read", async () => {
    await ada.getByRole("button", { name: "New direct message" }).click();
    await ada.getByLabel("Find people").fill("grace");
    await ada.getByRole("button", { name: /Grace Hopper/ }).click();
    await ada.getByRole("button", { name: "Open", exact: true }).click();
    await expect(ada.getByRole("heading", { name: "Grace Hopper" })).toBeVisible();
    await say(ada, "psst");
    const link = grace.getByRole("link", { name: /Ada Lovelace/ });
    await expect(link).toContainText("1 unread");
    await link.click();
    await expect(messageOf(grace, "psst")).toBeVisible();
    await expect(link).not.toContainText("unread");
    await grace.reload();
    await expect(messageOf(grace, "psst")).toBeVisible();
    await expect(link).not.toContainText("unread");
  });

  await test.step("a muted conversation is quiet, also in another tab", async () => {
    await grace.getByRole("button", { name: /Details/ }).click();
    await grace.getByRole("button", { name: "Mute" }).click();
    await expect(grace.getByRole("button", { name: "Unmute" })).toBeVisible();
    await grace.keyboard.press("Escape");
    await grace.getByRole("link", { name: /design/ }).click();
    const link = grace.getByRole("link", { name: /Ada Lovelace/ });
    await expect(link.getByRole("img", { name: "muted" })).toBeVisible();
    const tab = await grace.context().newPage();
    await tab.goto(grace.url());
    const there = tab.getByRole("link", { name: /Ada Lovelace/ });
    await expect(there.getByRole("img", { name: "muted" })).toBeVisible();
    await say(ada, "psst again");
    await expect(link).toContainText("1 unread");
    await expect(link).not.toHaveClass(/font-semibold/);

    await link.click();
    await grace.getByRole("button", { name: /Details/ }).click();
    await grace.getByRole("button", { name: "Unmute" }).click();
    await expect(there.getByRole("img", { name: "muted" })).toHaveCount(0);
    await grace.keyboard.press("Escape");
    await tab.close();
  });

  await test.step("who is removed loses the channel at once", async () => {
    await createChannel(ada, "secret", ["Grace"], true);
    await grace.getByRole("link", { name: /secret/ }).click();
    await expect(grace.getByRole("heading", { name: "secret" })).toBeVisible();
    const link = grace.url();
    await ada.getByRole("button", { name: /Details/ }).click();
    await ada.getByRole("button", { name: "Remove", exact: true }).click();
    await expect(grace.getByRole("heading", { name: "Channel not found" })).toBeVisible();
    await expect(grace.getByRole("link", { name: /secret/ })).toHaveCount(0);
    await grace.goto(link);
    await expect(grace.getByRole("heading", { name: "Channel not found" })).toBeVisible();
    // The live connection still works for the other channels.
    await ada.goto(`/w/${workspace}`);
    await ada.getByRole("link", { name: /design/ }).click();
    await grace.getByRole("link", { name: /design/ }).click();
    await say(ada, "still here");
    await expect(messageOf(grace, "still here")).toBeVisible();
  });
});

test("a long history scrolls, and links open at their message", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  await together(ada, grace);
  const channel = new URL(ada.url()).pathname;
  // Over REST, in turns: someone may send 5 per second, and other tests run as the same people.
  const authorizations = await Promise.all([ada, grace].map(authorization));
  const ids: string[] = [];
  while (ids.length < 120) {
    const response = await ada.request.post(
      `/api/v1/channels/${channel.split("/").at(-1)}/messages`,
      {
        headers: { Authorization: authorizations[ids.length % 2] ?? "" },
        data: { clientId: crypto.randomUUID(), text: `line ${ids.length + 1}.` },
      },
    );
    if (response.status() === 201) ids.push(((await response.json()) as { id: string }).id);
    await ada.waitForTimeout(180);
  }

  await test.step("starts at the end and loads older messages", async () => {
    await grace.goto(channel);
    await expect(messageOf(grace, "line 120.")).toBeInViewport();
    const list = grace.getByRole("log");
    await expect(async () => {
      await list.evaluate((it) => it.scrollTo(0, 0));
      await expect(messageOf(grace, "line 1.")).toBeInViewport({ timeout: 500 });
    }).toPass();
  });

  await test.step("stays put when a message comes in", async () => {
    await say(ada, "fresh");
    await expect(grace.getByRole("button", { name: "New messages" })).toBeVisible();
    await expect(messageOf(grace, "line 1.")).toBeInViewport();
    await grace.getByRole("button", { name: "New messages" }).click();
    await expect(messageOf(grace, "fresh")).toBeInViewport();
  });

  await test.step("opens at a linked message, and goes on from there", async () => {
    await grace.goto(`${channel}?m=${ids[29]}`);
    await expect(messageOf(grace, "line 30.")).toBeInViewport();
    await expect(messageOf(grace, "fresh")).toHaveCount(0);
    // Not only for a moment: more messages load above and below.
    await grace.waitForTimeout(1_000);
    await expect(messageOf(grace, "line 30.")).toBeInViewport();
    await grace.getByRole("button", { name: "Jump to newest" }).click();
    await expect(messageOf(grace, "fresh")).toBeInViewport();
  });
});

test("signs out everywhere in this browser, and back in to the same place", async ({ browser }) => {
  const page = await signIn(browser, "ada");
  await createWorkspace(page, unique("solo"));
  await createChannel(page, "notes");
  const place = new URL(page.url()).pathname;
  const other = await page.context().newPage();
  await other.goto(place);
  await expect(other.getByRole("heading", { name: "notes" })).toBeVisible();

  await page.getByRole("button", { name: "Ada Lovelace" }).click();
  await page.getByRole("menuitem", { name: "Sign out" }).click();
  await page.getByRole("button", { name: "Logout" }).click(); // Keycloak asks to be sure
  await expect(page.getByLabel(/username/i)).toBeVisible();
  // The other tab follows, but does not sign in again by itself.
  await expect(other.getByRole("heading", { name: "You are signed out" })).toBeVisible();
  await other.getByRole("button", { name: "Sign in" }).click();
  await expect(other.getByLabel(/username/i)).toBeVisible();
  await other.getByLabel(/username/i).fill("ada");
  await other.getByLabel("Password", { exact: true }).fill("ada");
  await other.getByRole("button", { name: /sign in/i }).click();
  await expect(other.getByRole("heading", { name: "notes" })).toBeVisible();
  expect(new URL(other.url()).pathname).toBe(place);
});
