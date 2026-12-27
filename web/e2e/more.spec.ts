import { expect, type Page, test } from "@playwright/test";
import {
  breakable,
  createChannel,
  createWorkspace,
  invite,
  messageOf,
  reportsOf,
  say,
  signIn,
  together,
  unique,
} from "./people";

/** Harmless, but every virus scanner must refuse it. In parts, or one would refuse this file. */
const EICAR = ["X5O!P%@AP[4\\PZX54(P^)7CC)7}$", "EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*"].join(
  "",
);
const PATIENCE = { timeout: 30_000 }; // scans and the search index take a moment

const toSend = (page: Page) => page.getByRole("list", { name: "Files to send" });

async function attach(page: Page, name: string, mimeType: string, buffer: Buffer) {
  const chooser = page.waitForEvent("filechooser");
  await page.getByRole("button", { name: "Attach files" }).first().click();
  await (await chooser).setFiles({ name, mimeType, buffer });
}

test("files are scanned, sent, shown, downloaded and deleted", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  await together(ada, grace);
  const send = ada.getByRole("button", { name: "Send" });

  await test.step("a picture, without any text", async () => {
    await attach(ada, "plan.png", "image/png", await ada.screenshot());
    await expect(toSend(ada).getByText("plan.png")).toBeVisible();
    await expect(send).toBeDisabled();
    await expect(send).toBeEnabled(PATIENCE);
    await send.click();
    await expect(toSend(ada)).toHaveCount(0);
    const picture = grace.getByRole("button", { name: "Open plan.png" });
    await expect(picture.getByRole("img")).toBeVisible();
    await picture.click();
    await expect(grace.getByRole("img", { name: "Preview of plan.png" })).toBeVisible();
    await grace.keyboard.press("Escape");
  });

  await test.step("a file that is dropped, next to one with a virus", async () => {
    await attach(ada, "bad.txt", "text/plain", Buffer.from(EICAR));
    const data = await ada.evaluateHandle(() => {
      const transfer = new DataTransfer();
      transfer.items.add(new File(["some notes"], "notes.txt", { type: "text/plain" }));
      return transfer;
    });
    await ada.getByRole("log").dispatchEvent("drop", { dataTransfer: data });
    await expect(toSend(ada).getByText("This file has a virus.")).toBeVisible(PATIENCE);
    await expect(toSend(ada).getByText("10 B")).toBeVisible(PATIENCE);
    await ada.getByRole("textbox", { name: "Message #design" }).fill("my notes");
    await expect(send).toBeDisabled();
    await ada.getByRole("button", { name: "Remove bad.txt" }).click();
    await send.click();
  });

  await test.step("download, and delete", async () => {
    await messageOf(grace, "my notes")
      .getByRole("button", { name: /notes.txt/ })
      .click();
    const download = grace.waitForEvent("download");
    await grace.getByRole("button", { name: "Download" }).click();
    expect((await download).suggestedFilename()).toBe("notes.txt");
    await expect(grace.getByRole("button", { name: "Delete", exact: true })).toHaveCount(0);

    await messageOf(ada, "my notes")
      .getByRole("button", { name: /notes.txt/ })
      .click();
    await ada.getByRole("button", { name: "Delete", exact: true }).click();
    await ada.getByRole("button", { name: "Delete file" }).click();
    await expect(messageOf(ada, "my notes").getByText("File removed")).toBeVisible();
    await grace.reload();
    await expect(messageOf(grace, "my notes").getByText("File removed")).toBeVisible();
  });
});

test("search finds messages, replies and files", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  await together(ada, grace);
  await say(ada, "The marmalade budget is final");
  const root = messageOf(ada, "marmalade");
  await root.hover();
  await root.getByRole("button", { name: "Reply in thread" }).click();
  await say(ada, "Hidden pineapple", /^Reply$/);
  await ada.getByRole("button", { name: "Close thread" }).click();
  await attach(ada, "rhubarb.txt", "text/plain", Buffer.from("about pies"));
  await expect(ada.getByRole("button", { name: "Send" })).toBeEnabled(PATIENCE);
  await ada.getByRole("button", { name: "Send" }).click();

  const field = grace.getByRole("combobox", { name: "Search" });
  /** The index follows a moment later, so ask until it is there. */
  async function look(text: string, result: RegExp) {
    await expect(async () => {
      await grace.keyboard.press("Escape");
      await grace.keyboard.press("Control+k");
      await field.fill(text);
      await expect(grace.getByRole("option", { name: result })).toBeVisible({ timeout: 2_000 });
    }).toPass(PATIENCE);
    return grace.getByRole("option", { name: result });
  }

  await test.step("channels at once, and messages from the server", async () => {
    await grace.keyboard.press("Control+k");
    await field.fill("desi");
    await expect(grace.getByRole("option", { name: "design" })).toBeVisible();
    const hit = await look("marmalade", /budget/);
    await expect(hit.locator("mark")).toHaveText("marmalade");
    await field.press("Enter");
    await expect(messageOf(grace, "marmalade")).toBeInViewport();
    expect(new URL(grace.url()).searchParams.get("m")).toBeTruthy();
  });

  await test.step("a reply opens its thread", async () => {
    await look("pineapple", /Hidden/);
    await field.press("Enter");
    const thread = grace.getByRole("complementary", { name: "Thread" });
    await expect(thread.getByText("Hidden pineapple")).toBeVisible();
    await expect(messageOf(grace, "marmalade").first()).toBeVisible();
  });

  await test.step("the page with every result", async () => {
    await look("rhubarb", /rhubarb.txt/);
    await grace.getByRole("option", { name: /All results/ }).click();
    const results = grace.getByRole("list", { name: "Results" });
    await grace.getByRole("button", { name: "Messages" }).click();
    await expect(grace.getByText("Nothing found")).toBeVisible();
    await grace.getByRole("button", { name: "Files" }).click();
    await results.getByRole("button", { name: /rhubarb.txt/ }).click();
    await expect(grace.getByRole("dialog", { name: "rhubarb.txt" })).toBeVisible();
    await grace.keyboard.press("Escape");
    await grace.getByRole("button", { name: "From anyone" }).click();
    await grace.getByRole("dialog").getByRole("button", { name: /Grace/ }).click();
    await expect(grace.getByText("Nothing found")).toBeVisible();
    await grace.goBack();
    await expect(results.getByRole("button", { name: /rhubarb.txt/ })).toBeVisible();
  });
});

test("the bell rings, and pushes open what they are about", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const workspace = await together(ada, grace);
  const design = new URL(grace.url()).pathname;
  await createChannel(ada, "random", ["Grace"]);
  await expect(grace.getByRole("link", { name: /random/ })).toBeVisible();

  // Other tests notify Grace too, so look for this one.
  const text = `look here ${workspace}`;
  await test.step("a mention elsewhere", async () => {
    const message = ada.getByRole("textbox", { name: "Message #random" });
    await message.pressSequentially(`${text} @gra`);
    await expect(ada.getByRole("option", { name: "Grace Hopper" })).toBeVisible();
    await message.press("Enter");
    await message.press("Enter");
    const bell = grace.getByRole("button", { name: /^Notifications, \d+ unread/ });
    await expect(bell).toBeVisible(PATIENCE);
    await bell.click();
    await grace.getByRole("button", { name: text }).first().click();
    await expect(grace.getByRole("heading", { name: "random" })).toBeVisible();
    await expect(messageOf(grace, text)).toBeInViewport();
    await grace.getByRole("button", { name: /^Notifications/ }).click();
    await expect(grace.getByRole("button", { name: text }).first()).not.toContainText("Unread");
    await grace.keyboard.press("Escape");
  });

  await test.step("a push shows without the message, and opens in the open tab", async () => {
    const origin = new URL(grace.url()).origin;
    await grace.context().grantPermissions(["notifications"], { origin });
    const cdp = await grace.context().newCDPSession(grace);
    const registered = new Promise<string>((resolve) =>
      cdp.on("ServiceWorker.workerRegistrationUpdated", ({ registrations }) => {
        const mine = registrations.find((it) => it.scopeURL.startsWith(origin));
        if (mine) resolve(mine.registrationId);
      }),
    );
    await cdp.send("ServiceWorker.enable");
    const push = {
      origin,
      registrationId: await registered,
      data: JSON.stringify({ title: "Ada mentioned you", body: "", link: design }),
    };
    // Chromium forgets a notification if asked for the list while it is still showing it. So
    // leave it alone for a moment, and send the push again if that was too short.
    await expect(async () => {
      await cdp.send("ServiceWorker.deliverPushMessage", push);
      await grace.waitForTimeout(1000);
      const shown = await grace.evaluate(async () => {
        const registration = await navigator.serviceWorker.ready;
        return (await registration.getNotifications()).map((it) => [it.title, it.tag]);
      });
      expect(shown).toEqual([["Ada mentioned you", design]]);
    }).toPass({ timeout: 20_000 });
    // Nothing can click a system notification here, so this is what the worker sends on a click.
    await grace.evaluate((link) => {
      const data = { type: "open-link", link };
      navigator.serviceWorker.dispatchEvent(new MessageEvent("message", { data }));
    }, design);
    await expect(grace.getByRole("heading", { name: "design" })).toBeVisible();
    expect(grace.url()).toContain(workspace);
  });
});

test("settings: a picture, quiet hours and sessions", async ({ browser }) => {
  const userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Firefox/140.0";
  const [page, other] = await Promise.all([
    signIn(browser, "grace", "/?choose", { permissions: ["notifications"] }),
    signIn(browser, "grace", "/?choose", { userAgent }),
  ]);
  await createWorkspace(page, unique("solo"));
  await page.getByRole("button", { name: "Grace Hopper" }).click();
  await page.getByRole("menuitem", { name: "Settings" }).click();

  await test.step("picture", async () => {
    const chooser = page.waitForEvent("filechooser");
    await page.getByRole("button", { name: "Change picture" }).click();
    const buffer = await page.screenshot();
    await (await chooser).setFiles({ name: "me.png", mimeType: "image/png", buffer });
    await expect(page.getByRole("button", { name: "Uploading…" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Change picture" })).toBeEnabled(PATIENCE);
    await expect(page.locator("main img, img").first()).toBeVisible();
  });

  await test.step("quiet hours", async () => {
    await page.getByRole("link", { name: "Notifications" }).click();
    await expect(page.getByRole("button", { name: "Turn on here" })).toBeVisible();
    await page.getByRole("checkbox", { name: /Quiet hours/ }).setChecked(true);
    await page.getByLabel("From").fill("21:30");
    await page.getByRole("button", { name: "Save" }).click();
    await expect(page.getByRole("status").filter({ hasText: "Saved" })).toBeVisible();
    await page.reload();
    await expect(page.getByLabel("From")).toHaveValue("21:30");
    await page.getByRole("checkbox", { name: /Quiet hours/ }).setChecked(false);
    await page.getByRole("button", { name: "Save" }).click();
    await expect(page.getByRole("status").filter({ hasText: "Saved" })).toBeVisible();
  });

  await test.step("sessions", async () => {
    await page.getByRole("link", { name: "Sessions" }).click();
    const old = page.getByRole("listitem").filter({ hasText: "Firefox on Windows" });
    await expect(old.first()).toBeVisible();
    // Also those of earlier runs.
    for (let left = await old.count(); left > 0; left--) {
      await old.first().getByRole("button", { name: "Sign out" }).click();
      await expect(old).toHaveCount(left - 1);
    }
    await other.reload();
    await expect(other.getByLabel(/username/i)).toBeVisible();
  });
});

test("admins manage a workspace", async ({ browser }) => {
  const page = await signIn(browser, "ada");
  const name = unique("firm");
  await createWorkspace(page, name);
  await invite(page, name, "grace@example.com");
  await page.getByRole("button", { name }).click();
  await page.getByRole("menuitem", { name: "Manage workspace" }).click();

  await test.step("roles, and the last owner stays", async () => {
    await page.getByLabel("Role of Ada Lovelace").selectOption("MEMBER");
    await expect(page.getByRole("alert")).toHaveText("Make someone else an owner first.");
    await expect(page.getByLabel("Role of Ada Lovelace")).toHaveValue("OWNER");
    await page.getByLabel("Role of Grace Hopper").selectOption("ADMIN");
    await expect(page.getByLabel("Role of Grace Hopper")).toHaveValue("ADMIN");
  });

  await test.step("invitations", async () => {
    await page.getByRole("link", { name: "Invitations" }).click();
    await page.getByRole("button", { name: "Invite people" }).click();
    await page.getByLabel("Email addresses").fill("new@example.com");
    await page.getByRole("button", { name: "Invite", exact: true }).click();
    const waiting = page.getByRole("listitem").filter({ hasText: "new@example.com" });
    await expect(waiting).toContainText("Member, invited by Ada Lovelace");
    await waiting.getByRole("button", { name: "Revoke" }).click();
    await expect(waiting).toHaveCount(0);
  });

  await test.step("name and legal hold", async () => {
    await page.getByRole("link", { name: "General" }).click();
    await page.getByLabel("Name").fill(`${name} & co`);
    await page.getByRole("button", { name: "Save" }).click();
    await expect(page.getByRole("heading", { name: `Manage ${name} & co` })).toBeVisible();
    await page.getByRole("link", { name: "Legal hold" }).click();
    await page.getByLabel("Reason").fill("Case 12");
    await page.getByRole("button", { name: "Set a legal hold" }).click();
    await expect(page.getByText("This workspace is under legal hold.")).toBeVisible();
    await page.getByRole("button", { name: "Lift the legal hold" }).click();
    await expect(page.getByText("There is no legal hold.")).toBeVisible();
  });

  await test.step("remove someone, and read it back in the audit log", async () => {
    await page.getByRole("link", { name: "Members" }).click();
    const grace = page.getByRole("listitem").filter({ hasText: "Grace Hopper" });
    await grace.getByRole("button", { name: "Remove" }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Remove" }).click();
    await expect(grace).toHaveCount(0);
    await page.getByRole("link", { name: "Audit log" }).click();
    const log = page.getByRole("list", { name: "Audit log" });
    await expect(log).toContainText("Ada Lovelace set a legal hold: Case 12");
    await expect(log).toContainText("Ada Lovelace invited new@example.com as member");
    await page.getByLabel("Show").selectOption("ROLE_CHANGED");
    await expect(log.getByRole("listitem")).toHaveCount(1);
    await expect(log).toContainText("made Grace Hopper admin instead of member");
  });
});

test("a deleted workspace is gone for everyone at once, and can come back", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const name = await together(ada, grace);
  const word = unique("treasure");
  await say(ada, word);
  await expect(messageOf(grace, word)).toBeVisible();

  await test.step("everyone is out", async () => {
    await ada.getByRole("button", { name }).click();
    await ada.getByRole("menuitem", { name: "Manage workspace" }).click();
    await ada.getByRole("link", { name: "General" }).click();
    await ada.getByRole("button", { name: "Delete workspace" }).click();
    await ada.getByLabel(/to confirm/).fill(name);
    await ada.getByRole("button", { name: "Delete", exact: true }).click();
    await expect(ada.getByRole("heading", { name: "Deleted workspaces" })).toBeVisible();
    await expect(grace.getByRole("heading", { name: "This workspace was deleted" })).toBeVisible();
  });

  await test.step("and back, with what was said and found", async () => {
    await ada.getByRole("button", { name: `Restore ${name}` }).click();
    await expect(messageOf(grace, word)).toBeVisible();
    await ada.getByRole("link", { name, exact: true }).click();
    await ada.getByRole("link", { name: /design/ }).click();
    await say(ada, "we are back");
    await expect(messageOf(grace, "we are back")).toBeVisible();
    await expect(async () => {
      await grace.goto(`/w/${name}/search?q=${word}`);
      await expect(grace.getByRole("main").getByText(word).first()).toBeVisible({ timeout: 2_000 });
    }).toPass({ timeout: 20_000 });
  });
});

test("reports how it goes, without what people write", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const told = reportsOf(ada);
  const connection = await breakable(ada, /\/ws\/chat/);
  await ada.reload(); // only a new socket can be cut
  const refused: string[] = [];
  ada.on("console", (it) => it.type() === "error" && refused.push(it.text()));
  await together(ada, grace);
  const text = unique("private");
  await say(ada, text);
  await expect(messageOf(grace, text)).toBeVisible();
  await ada.evaluate((secret) => {
    setTimeout(() => {
      throw new Error(secret);
    });
  }, text);

  await connection.cut();
  await ada.waitForTimeout(500);
  connection.restore();

  await expect.poll(told, { timeout: 15_000 }).toContain("chat send");
  await expect.poll(told, { timeout: 15_000 }).toContain("chat offline");
  await expect.poll(told, { timeout: 15_000 }).toContain("error in the browser");
  expect(told()).not.toContain(text);
  expect(refused.filter((it) => it.includes("Content Security Policy"))).toEqual([]);
});
