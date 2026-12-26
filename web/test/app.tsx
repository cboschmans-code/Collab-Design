import { createApiClients } from "@collab/api-client";
import { QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import type { ReactNode } from "react";
import { MemoryRouter } from "react-router";
import { vi } from "vitest";
import { ApiContext } from "@/shared/api";
import { AuthSession, SessionContext } from "@/shared/auth";
import { type ChatSocket, SocketContext } from "@/shared/realtime";
import { Toaster } from "@/shared/ui";
import { ADA, queryClient } from "./chat/samples";

export type Serve = (request: Request, url: URL) => object | null | Promise<object | null>;

export const problem = (status: number, code: string) => Response.json({ code }, { status });

/** Shows something as Ada, with a server that answers what the test says. Null is a 204. */
export function show(children: ReactNode, serve: Serve, path = "/") {
  const session = new AuthSession({ baseUrl: "/", onSignedOut: vi.fn() });
  vi.spyOn(session, "refresh").mockResolvedValue("t");
  const user = {
    id: ADA,
    displayName: "Ada Lovelace",
    email: "ada@example.com",
    timezone: "UTC",
  };
  session.store.setState({ session: { token: "t", expiresAt: Date.now() + 1e6, user } });
  const send = vi.fn();
  const socket = {
    send,
    watch: () => () => undefined,
    on: () => () => undefined,
    status: { getState: () => ({ online: true }), subscribe: () => () => undefined },
  };
  const api = createApiClients({
    baseUrl: "http://localhost",
    fetch: async (request) => {
      const answer = await serve(request, new URL(request.url));
      if (answer instanceof Response) return answer;
      return answer ? Response.json(answer) : new Response(null, { status: 204 });
    },
  });
  const client = queryClient();
  render(
    <MemoryRouter initialEntries={[path]}>
      <SessionContext value={session}>
        <ApiContext value={api}>
          <SocketContext value={socket as unknown as ChatSocket}>
            <QueryClientProvider client={client}>
              {children}
              <Toaster />
            </QueryClientProvider>
          </SocketContext>
        </ApiContext>
      </SessionContext>
    </MemoryRouter>,
  );
  return { client, send, session };
}
