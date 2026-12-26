import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, test, vi } from "vitest";
import { ChatContext } from "@/features/chat/context";
import { Composer } from "@/features/chat/messages/Composer";
import type { Outbox } from "@/features/chat/model/outbox";
import { bytesText } from "@/shared/lib";
import { problem, type Serve, show } from "./app";
import { channel, id } from "./chat/samples";

let puts: FakeStorage[] = [];

/** Storage, as far as an upload sees it. */
class FakeStorage {
  upload: { onprogress?: (event: object) => void } = {};
  status = 0;
  headers: Record<string, string> = {};
  onload?: () => void;
  onerror?: () => void;
  onabort?: () => void;
  open = vi.fn();
  setRequestHeader(name: string, value: string) {
    this.headers[name] = value;
  }
  send() {
    puts.push(this);
  }
  abort() {
    this.onabort?.();
  }
  answer(status: number) {
    this.status = status;
    this.onload?.();
  }
}

let status = "SCANNING";
let deletes: string[] = [];
let uploads: unknown[] = [];

const serve: Serve = async (request, url) => {
  const [, assetId = ""] = /assets\/([^/]+)/.exec(url.pathname) ?? [];
  if (url.pathname.endsWith("/uploads")) {
    uploads.push(await request.json());
    return {
      assetId: id(100 + uploads.length),
      uploadUrl: "http://storage/x",
      headers: { "Content-Type": "text/plain" },
      expiresAt: "",
    };
  }
  if (url.pathname.endsWith("/complete")) return { id: assetId, status: "SCANNING" };
  if (request.method === "DELETE") {
    if (status === "SCANNING") return problem(409, "ASSET_NOT_READY");
    deletes.push(assetId);
    return null;
  }
  return url.pathname.startsWith("/api/v1/assets/") ? { id: assetId, status } : { items: [] };
};

const file = (name: string, size = 1_500) => {
  const it = new File(["x"], name, { type: "text/plain" });
  Object.defineProperty(it, "size", { value: size });
  return it;
};

let place = 50;
let enqueue = vi.fn();

function showComposer() {
  // Uploads stay with their channel, so every test has its own.
  const here = channel({ id: id(++place) });
  enqueue = vi.fn();
  show(
    <ChatContext value={{ add: enqueue } as unknown as Outbox}>
      <Composer channel={here} placeholder="Message" />
    </ChatContext>,
    serve,
  );
  const input = document.querySelector<HTMLInputElement>("input[type=file]");
  if (!input) throw new Error("no file input");
  return { here, input, keyboard: userEvent.setup() };
}

const send = () => screen.getByRole<HTMLButtonElement>("button", { name: "Send" });

beforeEach(() => {
  puts = [];
  uploads = [];
  deletes = [];
  status = "SCANNING";
  vi.stubGlobal("XMLHttpRequest", FakeStorage);
});

test("a message waits until its files are checked, and may be just files", async () => {
  const { here, input, keyboard } = showComposer();
  await keyboard.upload(input, file("notes.txt"));
  await waitFor(() => expect(puts).toHaveLength(1));
  expect(uploads).toEqual([
    {
      workspaceId: here.workspaceId,
      ownerType: "CHANNEL",
      ownerId: here.id,
      fileName: "notes.txt",
      contentType: "text/plain",
      sizeBytes: 1_500,
    },
  ]);
  puts[0]?.upload.onprogress?.({ loaded: 750, total: 1_500 });
  expect(await screen.findByText("Uploading… 50%")).toBeTruthy();
  expect(puts[0]?.headers).toEqual({ "Content-Type": "text/plain" });
  await keyboard.type(screen.getByLabelText("Message"), "hi{Enter}");
  expect(enqueue).not.toHaveBeenCalled();

  puts[0]?.answer(200);
  expect(await screen.findByText("Scanning…")).toBeTruthy();
  expect(send().disabled).toBe(true);
  await keyboard.clear(screen.getByLabelText("Message"));
  status = "READY";
  expect(await screen.findByText("1.5 kB", {}, { timeout: 3_000 })).toBeTruthy();
  await keyboard.click(send());
  expect(enqueue).toHaveBeenCalledWith(
    expect.objectContaining({ channelId: here.id, text: "", assetIds: [id(101)] }),
  );
  expect(screen.queryByText("notes.txt")).toBeNull();
  expect(deletes).toEqual([]);
});

test("says what is wrong with a file, and lets the message go without it", async () => {
  const { input, keyboard } = showComposer();
  status = "QUARANTINED";
  await keyboard.upload(input, [
    file("empty.txt", 0),
    file("huge.txt", 104_857_601),
    file("lost.txt"),
    file("virus.txt"),
  ]);
  await waitFor(() => expect(puts).toHaveLength(2));
  puts[0]?.answer(403);
  puts[1]?.answer(200);
  expect(await screen.findByText("This file is empty.")).toBeTruthy();
  expect(screen.getByText("Files can be at most 100 MB.")).toBeTruthy();
  expect(await screen.findByText("The upload did not work. Try again.")).toBeTruthy();
  expect(await screen.findByText("This file has a virus.", {}, { timeout: 3_000 })).toBeTruthy();
  await keyboard.type(screen.getByLabelText("Message"), "hello");
  expect(send().disabled).toBe(true);
  for (const it of screen.getAllByRole("button", { name: /^Remove/ })) await keyboard.click(it);
  await keyboard.click(send());
  expect(enqueue).toHaveBeenCalledTimes(1);
  expect(enqueue.mock.calls[0]?.[0]).not.toHaveProperty("assetIds");
  expect(deletes).toEqual([id(102)]); // the others never arrived
});

test("deletes a file that is removed while it is checked, once that is possible", async () => {
  const { input, keyboard } = showComposer();
  await keyboard.upload(input, file("oops.txt"));
  await waitFor(() => expect(puts).toHaveLength(1));
  puts[0]?.answer(200);
  await screen.findByText("Scanning…");
  await keyboard.click(screen.getByRole("button", { name: "Remove oops.txt" }));
  expect(screen.queryByText("oops.txt")).toBeNull();
  status = "READY";
  await waitFor(() => expect(deletes).toEqual([id(101)]), { timeout: 4_500 });
});

test("writes sizes the way people do", () => {
  expect([1, 999, 1_000, 9_960, 999_499, 999_500, 1_400_000, 104_857_600].map(bytesText)).toEqual([
    "1 B",
    "999 B",
    "1.0 kB",
    "10 kB",
    "999 kB",
    "1.0 MB",
    "1.4 MB",
    "105 MB",
  ]);
});
