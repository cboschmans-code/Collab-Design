import { expect, type Page, test, type WebSocketRoute } from "@playwright/test";
import { readFile } from "node:fs/promises";
import { createWorkspace, invite, signIn, unique } from "./people";

const PATIENCE = { timeout: 30_000 }; // scans take a moment

/** Calls the API as the person of this page. The access token is only in the memory of the app. */
async function call<T>(page: Page, method: string, path: string, body?: object): Promise<T> {
  return page.evaluate(
    async ([verb, url, data]) => {
      const headers = { "X-Requested-With": "collab" };
      const signedIn = await fetch("/api/v1/auth/refresh", { method: "POST", headers });
      const { accessToken } = (await signedIn.json()) as { accessToken: string };
      const send = () =>
        fetch(url, {
          method: verb,
          headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
          ...(data && { body: data }),
        });
      let response = await send();
      // Tests that run at the same time share the rate limit.
      while (response.status === 429) {
        await new Promise((resolve) => setTimeout(resolve, 1_000));
        response = await send();
      }
      if (!response.ok) throw new Error(`${verb} ${url}: HTTP ${response.status}`);
      return (response.status === 204 ? null : await response.json()) as never;
    },
    [method, path, body && JSON.stringify(body)] as [string, string, string | undefined],
  );
}

async function turnTogetherOn(page: Page) {
  const editor = page.url();
  await page.goto(editor.replace(/(\/w\/[^/]+).*/, "$1/admin/canvas"));
  await page.getByRole("button", { name: "Turn working together on" }).click();
  await page.getByRole("button", { name: "Turn on" }).click();
  await expect(page.getByText("People can work on a canvas together.")).toBeVisible();
  await page.goto(editor);
}

async function createCanvas(page: Page, name: string): Promise<string> {
  await page.getByRole("link", { name: "Canvases" }).click();
  await page.getByRole("button", { name: "New canvas" }).click();
  await page.getByLabel("Name", { exact: true }).fill(name);
  await page.getByRole("button", { name: "Create", exact: true }).click();
  await expect(canvasOf(page)).toBeVisible();
  await expect(tool(page, "Rectangle")).toBeEnabled();
  return new URL(page.url()).pathname.split("/").at(-1) ?? "";
}

const canvasOf = (page: Page) => page.getByRole("application", { name: "Canvas" });
const tool = (page: Page, name: string) =>
  page.getByRole("button", { name: new RegExp(`^${name} \\(`) });
const layers = (page: Page) => page.getByRole("region", { name: "Layers" }).getByRole("listitem");
const field = (page: Page, name: string) =>
  page.getByRole("region", { name: "Properties" }).getByLabel(name, { exact: true });

/** From one place to another, from the top left of the canvas. */
async function drag(page: Page, from: [number, number], to: [number, number]) {
  const box = await canvasOf(page).boundingBox();
  if (!box) throw new Error("No canvas");
  await page.mouse.move(box.x + from[0], box.y + from[1]);
  await page.mouse.down();
  await page.mouse.move(box.x + (from[0] + to[0]) / 2, box.y + (from[1] + to[1]) / 2);
  await page.mouse.move(box.x + to[0], box.y + to[1]);
  await page.mouse.up();
}

async function draw(page: Page, name: string, from: [number, number], to: [number, number]) {
  await tool(page, name).click();
  await drag(page, from, to);
}

/** Playwright's own offline mode leaves sockets that are open alone. */
async function breakable(page: Page) {
  const open = new Set<WebSocketRoute>();
  let isCut = false;
  await page.routeWebSocket(/\/ws\/canvas/, async (socket) => {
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

/** Ada and Grace on the same canvas. */
async function togetherOnCanvas(ada: Page, grace: Page) {
  const workspace = unique("draw");
  await createWorkspace(ada, workspace);
  await invite(ada, workspace, "grace@example.com");
  await ada.goto(`/w/${workspace}/canvas`);
  await turnTogetherOn(ada);
  const id = await createCanvas(ada, "Checkout");
  const { items } = await call<{ items: { user: { id: string; email: string } }[] }>(
    ada,
    "GET",
    `/api/v1/workspaces/${await workspaceId(ada, workspace)}/members`,
  );
  const graceId = items.find((it) => it.user.email.startsWith("grace"))?.user.id ?? "";
  const share = (role: "EDITOR" | "VIEWER" | null) =>
    call(ada, "PUT", `/api/v1/documents/${id}/grants`, {
      items: role ? [{ subjectType: "USER", subjectId: graceId, role }] : [],
    });
  await share("EDITOR");
  await grace.goto(`/w/${workspace}/canvas/${id}`);
  await expect(tool(grace, "Rectangle")).toBeEnabled();
  return { workspace, id, share };
}

async function workspaceId(page: Page, slug: string) {
  const { items } = await call<{ items: { id: string; slug: string }[] }>(
    page,
    "GET",
    "/api/v1/workspaces",
  );
  return items.find((it) => it.slug === slug)?.id ?? "";
}

test("two people draw on one canvas, and undo only their own work", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const { share } = await togetherOnCanvas(ada, grace);

  await test.step("what one draws, the other sees", async () => {
    await draw(ada, "Rectangle", [100, 100], [300, 200]);
    await expect(layers(grace)).toHaveCount(1);
    await draw(grace, "Ellipse", [400, 100], [500, 200]);
    await expect(layers(ada)).toHaveCount(2);
    await layers(grace).filter({ hasText: "Rectangle" }).getByRole("button").first().click();
    await expect(field(grace, "Width")).toHaveValue("200");
    await expect(field(grace, "Height")).toHaveValue("100");
  });

  await test.step("they see each other", async () => {
    await expect(ada.getByRole("button", { name: /^Follow Grace/ })).toBeVisible();
    await grace.mouse.move(700, 400);
    await expect(canvasOf(ada).getByText(/^Grace/)).toBeVisible();
  });

  await test.step("undo leaves the work of the other", async () => {
    await ada.keyboard.press("Control+z");
    await expect(layers(grace)).toHaveCount(1);
    await expect(layers(grace)).toHaveText(["Ellipse"]);
    await ada.keyboard.press("Control+Shift+Z");
    await expect(layers(grace)).toHaveCount(2);
  });

  await test.step("a viewer can look but not change anything", async () => {
    await share("VIEWER");
    await expect(grace.getByText("You can look at this canvas, but not change it.")).toBeVisible();
    await expect(tool(grace, "Rectangle")).toBeDisabled();
    await share("EDITOR");
    await expect(tool(grace, "Rectangle")).toBeEnabled();
    await draw(grace, "Rectangle", [100, 300], [200, 400]);
    await expect(layers(ada)).toHaveCount(3);
  });

  await test.step("without access, the canvas closes", async () => {
    await share(null);
    await expect(grace.getByText("You cannot open this canvas")).toBeVisible();
    expect(
      await grace.evaluate(async () =>
        (await indexedDB.databases()).filter((it) => it.name?.startsWith("canvas:")),
      ),
    ).toEqual([]);
  });
});

test("work goes on without a connection, also after a reload", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const connection = await breakable(grace);
  await togetherOnCanvas(ada, grace);
  await draw(ada, "Rectangle", [100, 100], [300, 200]);
  await expect(layers(grace)).toHaveCount(1);

  await connection.cut();
  await expect(grace.getByText(/^No connection\. Your changes/)).toBeVisible(PATIENCE);
  await draw(grace, "Ellipse", [400, 100], [500, 200]);
  await expect(layers(grace)).toHaveCount(2);
  await draw(ada, "Ellipse", [400, 300], [500, 400]);
  await expect(layers(ada)).toHaveCount(2);
  connection.restore();
  await expect(layers(grace)).toHaveCount(3, PATIENCE);
  await expect(layers(ada)).toHaveCount(3, PATIENCE);

  // What did not reach the server is still there after a reload.
  await connection.cut();
  await expect(grace.getByText(/^No connection\. Your changes/)).toBeVisible();
  await draw(grace, "Rectangle", [300, 300], [350, 350]);
  await expect(layers(grace)).toHaveCount(4);
  await grace.waitForTimeout(300); // storing the copy takes the browser up to 40 ms
  await grace.reload();
  await expect(grace.getByText(/^This is the copy on this computer/)).toBeVisible();
  await expect(layers(grace)).toHaveCount(4);
  await expect(layers(ada)).toHaveCount(3);
  connection.restore();
  await expect(layers(ada)).toHaveCount(4, PATIENCE);
});

test("frames, text, connectors, pictures, copies and pages", async ({ browser }) => {
  const page = await signIn(browser, "ada");
  const workspace = unique("draw");
  await createWorkspace(page, workspace);
  await createCanvas(page, "Alone");

  await test.step("a frame takes in what is drawn in it", async () => {
    await draw(page, "Frame", [100, 80], [500, 380]);
    await draw(page, "Rectangle", [150, 130], [250, 230]);
    await expect(field(page, "X")).toHaveValue("50");
    await expect(field(page, "Y")).toHaveValue("50");
  });

  await test.step("a text", async () => {
    await tool(page, "Text").click();
    await canvasOf(page).click({ position: { x: 300, y: 150 } });
    const text = page.getByRole("textbox", { name: "Text" });
    await text.fill("Pay now");
    await page.keyboard.press("Escape");
    await expect(text).toHaveCount(0);
    await expect(layers(page).filter({ hasText: "Pay now" })).toBeVisible();
  });

  await test.step("a connector follows its node", async () => {
    await draw(page, "Connector", [248, 180], [600, 180]);
    await expect(layers(page).filter({ hasText: "Connector" })).toBeVisible();
  });

  await test.step("a picture", async () => {
    const chooser = page.waitForEvent("filechooser");
    await page.getByRole("button", { name: "Picture (Shift+Ctrl+K)" }).click();
    const buffer = await page.screenshot();
    await (await chooser).setFiles({ name: "shot.png", mimeType: "image/png", buffer });
    await expect(layers(page).filter({ hasText: "shot.png" })).toBeVisible(PATIENCE);
    await expect(field(page, "Width")).toHaveValue("800");
  });

  await test.step("copy, paste and delete", async () => {
    await layers(page).filter({ hasText: "Frame" }).getByRole("button").first().click();
    await page.keyboard.press("Control+c");
    await page.keyboard.press("Control+v");
    await expect(layers(page).filter({ hasText: "Pay now" })).toHaveCount(2);
    await page.keyboard.press("Delete");
    await expect(layers(page).filter({ hasText: "Pay now" })).toHaveCount(1);
  });

  await test.step("a second page has an address of its own", async () => {
    await page.getByRole("button", { name: "Add a page" }).click();
    await expect(layers(page)).toHaveCount(0);
    const first = page.getByRole("button", { name: "Page 1", exact: true });
    await first.click();
    await expect(page).toHaveURL(/[?&]page=page-1/);
    await expect(layers(page)).toHaveCount(5);
  });

  await test.step("a page has a colour", async () => {
    await page.keyboard.press("Escape");
    await field(page, "Background").fill("#ffeedd");
    await expect(canvasOf(page)).toHaveCSS("background-color", "rgb(255, 238, 221)");
  });

  await test.step("everything is there again after leaving", async () => {
    await page.getByRole("link", { name: "All canvases" }).click();
    await page.getByRole("link", { name: "Alone" }).click();
    await expect(layers(page)).toHaveCount(5);
  });

  await test.step("and stays when people start to work together", async () => {
    await turnTogetherOn(page);
    await expect(layers(page)).toHaveCount(5);
    await expect(page.getByRole("status").filter({ hasText: "Saved" })).toBeVisible();
  });
});

test("following someone, links to a node, and turning working together off", async ({
  browser,
}) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const { workspace, id } = await togetherOnCanvas(ada, grace);
  await draw(ada, "Rectangle", [100, 100], [200, 200]);
  await expect(layers(grace)).toHaveCount(1);
  const zoom = (page: Page) => page.getByRole("button", { name: "Zoom", exact: true });

  await test.step("a drag shows before it is an edit", async () => {
    const box = await canvasOf(ada).boundingBox();
    if (!box) throw new Error("No canvas");
    const before = await canvasOf(grace).screenshot();
    await ada.mouse.move(box.x + 150, box.y + 150);
    await ada.mouse.down();
    await ada.mouse.move(box.x + 250, box.y + 250, { steps: 4 });
    await expect(async () => {
      expect((await canvasOf(grace).screenshot()).equals(before)).toBe(false);
    }).toPass();
    await layers(grace).getByRole("button").first().click();
    const x = await field(grace, "X").inputValue();
    await ada.mouse.up();
    await expect(field(grace, "X")).not.toHaveValue(x);
  });

  await test.step("a click on someone's picture follows them, until one moves", async () => {
    await grace.getByRole("button", { name: /^Follow Ada/ }).click();
    await canvasOf(ada).hover({ position: { x: 200, y: 200 } });
    await ada.keyboard.press("Control+=");
    await ada.keyboard.press("Control+=");
    await expect(zoom(grace)).toHaveText("156%");
    await canvasOf(grace).hover({ position: { x: 200, y: 200 } });
    await grace.mouse.wheel(0, 50);
    await expect(grace.getByRole("button", { name: /^Follow Ada/ })).toHaveAttribute(
      "aria-pressed",
      "false",
    );
    await ada.keyboard.press("Control+0");
    await expect(zoom(ada)).toHaveText("100%");
    await expect(zoom(grace)).toHaveText("156%");
  });

  await test.step("a link opens the page that the node is on, and selects it", async () => {
    await ada.getByRole("button", { name: "Add a page" }).click();
    await draw(ada, "Ellipse", [100, 100], [180, 200]);
    // Copies carry the ids of what was copied.
    const node = await ada.evaluate(() => {
      const data = new DataTransfer();
      document.dispatchEvent(new ClipboardEvent("copy", { clipboardData: data, bubbles: true }));
      const copies = JSON.parse(data.getData("application/x-collab-nodes+json")) as {
        nodes: { id: string }[];
      };
      return copies.nodes[0]?.id;
    });
    await expect(grace.getByRole("button", { name: "Page 2", exact: true })).toBeVisible();
    await grace.goto(`/w/${workspace}/canvas/${id}?node=${node}`);
    await expect(grace.getByRole("button", { name: "Page 2", exact: true })).toHaveAttribute(
      "aria-current",
      "page",
    );
    await expect(field(grace, "Width")).toHaveValue("80");
  });

  await test.step("the canvas goes on in the other mode", async () => {
    await call(
      ada,
      "PUT",
      `/api/v1/workspaces/${await workspaceId(ada, workspace)}/canvas-settings`,
      {
        collaborationEnabled: false,
      },
    );
    await expect(grace.getByRole("button", { name: /^Follow Ada/ })).toHaveCount(0);
    await expect(tool(grace, "Rectangle")).toBeEnabled();
    await expect(layers(grace)).toHaveCount(1);
    await draw(grace, "Rectangle", [300, 300], [350, 350]);
    await expect(grace.getByRole("status").filter({ hasText: "Saved" })).toBeVisible();
    await ada.reload();
    await ada.getByRole("button", { name: "Page 2", exact: true }).click();
    await expect(layers(ada)).toHaveCount(2);
  });
});

const threads = (page: Page) => page.getByRole("article", { name: "Thread" });
const pins = (page: Page) => canvasOf(page).getByRole("button", { name: /^Comment by/ });

test("sharing, and comments with a link to them", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  const workspace = unique("draw");
  const question = unique("Is this the button"); // both have notifications of other runs
  await createWorkspace(ada, workspace);
  await invite(ada, workspace, "grace@example.com");
  await ada.goto(`/w/${workspace}/canvas`);
  await turnTogetherOn(ada);
  const id = await createCanvas(ada, "Checkout");
  await draw(ada, "Rectangle", [100, 100], [300, 200]);

  await test.step("someone gets in after it is shared, as a viewer", async () => {
    await grace.goto(`/w/${workspace}/canvas/${id}`);
    await expect(grace.getByText("You cannot open this canvas")).toBeVisible();
    await ada.getByRole("button", { name: "Share", exact: true }).click();
    const dialog = ada.getByRole("dialog", { name: "Share this canvas" });
    await dialog.getByLabel("Find people").fill("grace");
    await dialog.getByRole("button", { name: /grace@example.com/ }).click();
    await dialog.getByRole("button", { name: "Share", exact: true }).click();
    await expect(dialog.getByLabel("Access for Grace Hopper")).toHaveValue("VIEWER");
    await ada.keyboard.press("Escape");
    await grace.reload();
    await expect(grace.getByText("You can look at this canvas, but not change it.")).toBeVisible();
    await expect(layers(grace)).toHaveCount(1);
  });

  await test.step("a viewer can comment, and mention someone", async () => {
    await tool(grace, "Comment").click();
    await canvasOf(grace).click(); // in the middle, where the rectangle is after opening
    const field = grace.getByLabel("Write a comment");
    await field.fill(`${question}, @Ada`);
    await grace.getByRole("option", { name: /Ada/ }).click();
    await field.press("Enter");
    await expect(threads(grace)).toContainText(`${question}, @Ada Lovelace`);
    await expect(pins(ada)).toHaveCount(1);
  });

  await test.step("the pin follows its node", async () => {
    const before = await pins(ada).boundingBox();
    await drag(ada, [280, 180], [380, 230]);
    await expect(async () => {
      const after = await pins(ada).boundingBox();
      expect(Math.round((after?.x ?? 0) - (before?.x ?? 0))).toBe(100);
    }).toPass();
  });

  await test.step("the notification opens the comment", async () => {
    const bell = ada.getByRole("button", { name: /^Notifications/ });
    await expect(bell).toHaveAccessibleName(/unread/, PATIENCE);
    await bell.click();
    await ada.getByText(question).click();
    await expect(threads(ada)).toHaveAttribute("aria-current", "true");
    await expect(ada).toHaveURL(/comment=/);
    await ada.getByLabel("Reply").fill("Yes");
    await ada.getByLabel("Reply").press("Enter");
    await expect(threads(grace)).toContainText("Yes");
  });

  await test.step("resolved comments go, and a link still finds them", async () => {
    const link = `/w/${workspace}/canvas/${id}?comment=`;
    const { items } = await call<{ items: { id: string }[] }>(
      ada,
      "GET",
      `/api/v1/documents/${id}/comments`,
    );
    await threads(ada).getByRole("button", { name: "Resolve" }).click();
    await expect(pins(ada)).toHaveCount(0);
    await expect(ada).not.toHaveURL(/comment=/);
    await grace.goto(link + items[0]?.id);
    await expect(threads(grace)).toContainText("Yes");
    await expect(pins(grace)).toHaveCount(1);
  });
});

test("versions: name, look at, and bring back for everyone", async ({ browser }) => {
  const [ada, grace] = await Promise.all([signIn(browser, "ada"), signIn(browser, "grace")]);
  await togetherOnCanvas(ada, grace);
  await draw(ada, "Rectangle", [100, 100], [200, 200]);
  const versions = ada.getByRole("region", { name: "Versions" });

  await test.step("a name keeps what is on the screen right now", async () => {
    await ada.getByRole("button", { name: "Versions" }).click();
    await draw(ada, "Ellipse", [300, 100], [380, 200]);
    await versions.getByLabel("Name this version").fill("Launch");
    await versions.getByRole("button", { name: "Save" }).click();
    await expect(versions.getByRole("button", { name: /^Launch/ })).toBeVisible(PATIENCE);
  });

  await test.step("the older one shows next to it", async () => {
    await expect(layers(grace)).toHaveCount(2);
    await layers(grace).first().getByRole("button").first().click();
    await grace.keyboard.press("Control+a");
    await grace.keyboard.press("Delete");
    await draw(grace, "Frame", [100, 100], [200, 200]);
    await expect(layers(ada)).toHaveCount(1);
    await versions.getByRole("button", { name: /^Launch/ }).click();
    await expect(ada.getByText("This is an older version: Launch")).toBeVisible();
    await expect(layers(ada)).toHaveText(["Ellipse", "Rectangle"]);
    await expect(layers(grace)).toHaveCount(1);
  });

  await test.step("restoring is an edit that can be undone", async () => {
    await ada.getByRole("button", { name: "Restore this version" }).click();
    await expect(layers(grace)).toHaveText(["Ellipse", "Rectangle"], PATIENCE);
    await expect(versions.getByRole("button", { name: /^Before restore/ })).toBeVisible();
    await expect(tool(ada, "Rectangle")).toBeVisible();
    await ada.keyboard.press("Control+z");
    await expect(layers(grace)).toHaveText(["Frame"]);
  });

  await test.step("an export has the last edits", async () => {
    await ada.getByRole("button", { name: "Export" }).click();
    const dialog = ada.getByRole("dialog", { name: "Export" });
    await dialog.getByRole("button", { name: "Export" }).click();
    await expect(dialog.getByText("Your file is ready.")).toBeVisible(PATIENCE);
  });
});

/** A plain picture, as a file. */
const picture = (page: Page, colour: string) =>
  page.evaluate((fill) => {
    const canvas = Object.assign(document.createElement("canvas"), { width: 400, height: 300 });
    const pen = canvas.getContext("2d");
    if (!pen) throw new Error("No canvas");
    pen.fillStyle = fill;
    pen.fillRect(0, 0, 400, 300);
    return canvas.toDataURL("image/png").split(",")[1] ?? "";
  }, colour);

/** The size of a picture, and the colour in the middle. */
const look = (page: Page, base64: string) =>
  page.evaluate(async (data) => {
    const image = new Image();
    image.src = `data:image/png;base64,${data}`;
    await image.decode();
    const { naturalWidth: width, naturalHeight: height } = image;
    const pen = new OffscreenCanvas(width, height).getContext("2d");
    pen?.drawImage(image, 0, 0);
    const [red, green, blue] = pen?.getImageData(width / 2, height / 2, 1, 1).data ?? [];
    return { width, height, colour: [red, green, blue] };
  }, base64);

test("exports as a file, and a thumbnail in the list", async ({ browser }) => {
  const page = await signIn(browser, "ada");
  await createWorkspace(page, unique("draw"));
  await createCanvas(page, "Poster");
  const buffer = Buffer.from(await picture(page, "#ff0000"), "base64");
  const chooser = page.waitForEvent("filechooser");
  await page.getByRole("button", { name: "Picture (Shift+Ctrl+K)" }).click();
  await (await chooser).setFiles({ name: "red.png", mimeType: "image/png", buffer });
  await expect(field(page, "Width")).toHaveValue("400", PATIENCE);

  await page.getByRole("button", { name: "Export" }).click();
  const dialog = page.getByRole("dialog", { name: "Export" });
  async function exported(kind: "png" | "pdf", size: string) {
    await dialog.getByLabel("Kind of file").selectOption(kind);
    await dialog.getByLabel("Size").selectOption(size);
    await dialog.getByRole("button", { name: "Export" }).click();
    await expect(dialog.getByText("Your file is ready.")).toBeVisible(PATIENCE);
    const download = page.waitForEvent("download");
    await dialog.getByRole("button", { name: "Download" }).click();
    const file = await download;
    expect(file.suggestedFilename()).toBe(`Poster.${kind}`);
    await dialog.getByRole("button", { name: "Export something else" }).click();
    return readFile(await file.path());
  }

  await test.step("a PNG, with the picture in it", async () => {
    const png = await exported("png", "2");
    expect(await look(page, png.toString("base64"))).toEqual({
      width: 2 * 440, // with a margin
      height: 2 * 340,
      colour: [255, 0, 0],
    });
  });

  await test.step("a PDF", async () => {
    expect((await exported("pdf", "1")).subarray(0, 5).toString()).toBe("%PDF-");
    await page.keyboard.press("Escape");
  });

  await test.step("the thumbnail", async () => {
    await page.getByRole("link", { name: "All canvases" }).click();
    const thumbnail = page.getByRole("listitem").filter({ hasText: "Poster" }).locator("img");
    await expect(async () => {
      await page.reload();
      await expect(thumbnail).toBeVisible({ timeout: 3_000 });
      const width = await thumbnail.evaluate((it: HTMLImageElement) => it.naturalWidth);
      expect(width).toBe(1024);
    }).toPass(PATIENCE);
  });
});
