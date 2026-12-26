import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";
import { authorizedFetch } from "@/shared/api";
import { AuthSession, loginUrl, SignedOutError } from "@/shared/auth";

const user = { id: "u1", displayName: "Ada", email: "a@example.com", timezone: "UTC" };
const answer = (token: string, seconds = 600) =>
  Response.json({
    accessToken: token,
    expiresAt: new Date(Date.now() + seconds * 1_000).toISOString(),
    user,
  });

let sessions: AuthSession[];
const signedOut = vi.fn();
const fetched = vi.fn<(...args: Parameters<typeof fetch>) => Promise<Response>>();

function open() {
  const session = new AuthSession({ baseUrl: "/", onSignedOut: signedOut });
  sessions.push(session);
  return session;
}

beforeEach(() => {
  sessions = [];
  signedOut.mockReset();
  fetched.mockReset();
  vi.stubGlobal("fetch", fetched);
});
afterEach(() => {
  for (const it of sessions) it.close();
});

test("everyone who asks at the same time waits for one refresh", async () => {
  fetched.mockImplementation(() => Promise.resolve(answer("t1")));
  const session = open();
  expect(await Promise.all([session.token(), session.token(), session.refresh()])).toEqual([
    "t1",
    "t1",
    "t1",
  ]);
  expect(await session.token()).toBe("t1");
  expect(fetched).toHaveBeenCalledTimes(1);
  expect(fetched).toHaveBeenCalledWith(
    "/api/v1/auth/refresh",
    expect.objectContaining({ headers: { "X-Requested-With": "collab" }, credentials: "include" }),
  );
});

test("tabs pass each other the new token", async () => {
  fetched.mockImplementation(() => Promise.resolve(answer("t1")));
  const here = open();
  const there = open();
  await here.token();
  await vi.waitFor(() => expect(there.store.getState().session?.token).toBe("t1"));
  // The server refused an older one, but there is a newer one already.
  expect(await there.refresh("t0")).toBe("t1");
  expect(fetched).toHaveBeenCalledTimes(1);
});

test("without a session, the user has to sign in", async () => {
  fetched.mockResolvedValue(new Response(null, { status: 401 }));
  await expect(open().token()).rejects.toThrow(SignedOutError);
  expect(signedOut).toHaveBeenCalledOnce();
});

test("a server that is down does not sign anyone out", async () => {
  fetched.mockResolvedValueOnce(new Response(null, { status: 503 }));
  const session = open();
  await expect(session.token()).rejects.toThrow("503");
  expect(signedOut).not.toHaveBeenCalled();
  fetched.mockResolvedValueOnce(answer("t1"));
  expect(await session.token()).toBe("t1");
});

test("refreshes a minute before the token ends, and tries again when that fails", async () => {
  vi.useFakeTimers();
  fetched.mockResolvedValueOnce(answer("t1"));
  const session = open();
  await session.token();
  fetched.mockRejectedValueOnce(new TypeError("offline")).mockResolvedValueOnce(answer("t2"));
  await vi.advanceTimersByTimeAsync(539_000);
  expect(fetched).toHaveBeenCalledTimes(1);
  await vi.advanceTimersByTimeAsync(1_500);
  expect(fetched).toHaveBeenCalledTimes(2);
  await vi.advanceTimersByTimeAsync(5_000);
  expect(session.store.getState().session?.token).toBe("t2");
});

test("does not trust the clock of the computer", async () => {
  const wrong = answer("t1");
  // The server says it is an hour earlier than we think.
  const serverNow = Date.now() - 3_600_000;
  const body = { ...((await wrong.json()) as object), expiresAt: new Date(serverNow + 600_000) };
  fetched.mockResolvedValue(
    Response.json(body, { headers: { Date: new Date(serverNow).toUTCString() } }),
  );
  const session = open();
  await session.token();
  await session.token();
  expect(fetched).toHaveBeenCalledTimes(1);
});

test("a refused request goes out once more, with its body and a new token", async () => {
  const seen: string[] = [];
  fetched.mockImplementation(async (request) => {
    const { headers } = request as Request;
    seen.push(`${headers.get("Authorization")} ${await (request as Request).text()}`);
    return new Response(null, { status: 401 });
  });
  const send = authorizedFetch({
    token: () => Promise.resolve("old"),
    refresh: () => Promise.resolve("new"),
  });
  const response = await send(new Request("http://x/", { method: "POST", body: "hello" }));
  expect(response.status).toBe(401);
  expect(seen).toEqual(["Bearer old hello", "Bearer new hello"]);
});

describe("when the user does too much at once", () => {
  const send = authorizedFetch({
    token: () => Promise.resolve("token"),
    refresh: () => Promise.reject(new Error("not needed")),
  });
  const refused = (seconds: string) =>
    new Response(null, { status: 429, headers: { "Retry-After": seconds } });
  const post = () => send(new Request("http://x/", { method: "POST", body: "hello" }));
  const bodies = () =>
    Promise.all(fetched.mock.calls.map(([request]) => (request as Request).text()));
  beforeEach(() => void vi.useFakeTimers());
  afterEach(() => void vi.useRealTimers());

  test("waits as long as the server says, and sends the same again", async () => {
    fetched.mockResolvedValueOnce(refused("2")).mockResolvedValueOnce(new Response("done"));
    const response = post();
    await vi.advanceTimersByTimeAsync(1_900);
    expect(fetched).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(1_200);
    expect(await (await response).text()).toBe("done");
    expect(await bodies()).toEqual(["hello", "hello"]);
  });

  test("gives up after three times, or when it would take long", async () => {
    fetched.mockImplementation(() => Promise.resolve(refused("1")));
    const response = post();
    await vi.advanceTimersByTimeAsync(10_000);
    expect((await response).status).toBe(429);
    expect(fetched).toHaveBeenCalledTimes(3);

    fetched.mockReset().mockResolvedValueOnce(refused("30"));
    expect((await post()).status).toBe(429);
    expect(fetched).toHaveBeenCalledTimes(1);
  });
});

test("comes back to the same place after signing in", () => {
  expect(loginUrl({ pathname: "/w/acme", search: "?m=1&x=2" })).toBe(
    "/api/v1/auth/login?returnTo=%2Fw%2Facme%3Fm%3D1%26x%3D2",
  );
});
