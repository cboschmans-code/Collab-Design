import type { AuthSession } from "../auth";

/** Adds the token to each request. When the server refuses it, gets a new one and tries once more. */
export function authorizedFetch(session: Pick<AuthSession, "token" | "refresh">) {
  return async (request: Request): Promise<Response> => {
    const again = request.clone(); // a body can be sent only once
    const token = await session.token();
    const response = await send(request, token);
    return response.status === 401 ? send(again, await session.refresh(token)) : response;
  };
}

function send(request: Request, token: string): Promise<Response> {
  request.headers.set("Authorization", `Bearer ${token}`);
  request.headers.set("X-Request-Id", crypto.randomUUID());
  return fetch(request);
}
