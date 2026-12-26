import type { AuthSession } from "../auth";
import { traced } from "../telemetry";

const MOST_TRIES = 3;
/** The limits of single actions can ask for more. Then we rather tell the user. */
const LONGEST_WAIT_S = 5;

/**
 * Adds the token to each request. When the server refuses it, gets a new one and tries once more.
 * Waits when the user does too much at once: the server did nothing with a request that it answers
 * with 429, so it can be sent again, whatever it is.
 */
export function authorizedFetch(session: Pick<AuthSession, "token" | "refresh">) {
  const once = async (request: Request): Promise<Response> => {
    const again = request.clone(); // a body can be sent only once
    const token = await session.token();
    const response = await send(request, token);
    return response.status === 401 ? send(again, await session.refresh(token)) : response;
  };
  return async (request: Request): Promise<Response> => {
    for (let tries = 1; ; tries++) {
      const response = await once(request.clone());
      const seconds = Number(response.headers.get("Retry-After") ?? NaN);
      const canWait = response.status === 429 && seconds <= LONGEST_WAIT_S;
      if (!canWait || tries === MOST_TRIES) return response;
      // Not all at the same moment, or most of them are refused again.
      await sleep((seconds + Math.random()) * 1_000);
    }
  };
}

const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

function send(request: Request, token: string): Promise<Response> {
  request.headers.set("Authorization", `Bearer ${token}`);
  request.headers.set("X-Request-Id", crypto.randomUUID());
  return traced(request, (it) => fetch(it));
}
