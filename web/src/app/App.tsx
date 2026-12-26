import { QueryClientProvider } from "@tanstack/react-query";
import { useCallback, useEffect, useState } from "react";
import { createBrowserRouter, RouterProvider } from "react-router";
import { ApiProvider, createQueryClient } from "@/shared/api";
import {
  AuthSession,
  goToLogin,
  loginSucceeded,
  SessionContext,
  SignedOutError,
} from "@/shared/auth";
import { ChatSocket, SocketContext } from "@/shared/realtime";
import { measure, startTelemetry } from "@/shared/telemetry";
import { Button, Notice, Toaster } from "@/shared/ui";
import type { RuntimeConfig } from "./config";
import { routes } from "./routes";

type Boot = "starting" | "ready" | "unreachable" | "sign-in-failed" | "signed-out";

/** Signs in first: nothing works without a session. */
export function App({ config }: { config: RuntimeConfig }) {
  const [boot, setBoot] = useState<Boot>("starting");
  const [session] = useState(
    () =>
      new AuthSession({
        baseUrl: config.apiBaseUrl,
        onSignedOut: (why) => {
          // In another tab. Going to the sign-in page now could undo it: Keycloak may still know them.
          if (why === "signed-out") setBoot("signed-out");
          else if (!goToLogin()) setBoot("sign-in-failed");
        },
      }),
  );

  const start = useCallback((isRetry = false) => {
    session.token().then(
      () => {
        loginSucceeded();
        setBoot("ready");
        // Since the browser started to load the page.
        if (!isRetry) measure({ name: "page load", ms: performance.now() });
      },
      (error: unknown) => {
        // Without a session, we are on our way to the sign-in page.
        if (!(error instanceof SignedOutError)) setBoot("unreachable");
      },
    );
  }, [session]);
  useEffect(() => start(), [start]);
  useEffect(() => {
    void startTelemetry({
      endpoint: config.otelEndpoint,
      userId: () => session.store.getState().session?.user.id,
    });
  }, [config, session]);

  switch (boot) {
    case "starting":
      return null;
    case "unreachable":
      return (
        <Notice title="Collab cannot be reached">
          <p className="text-slate-600">Check your connection and try again.</p>
          <Button onClick={() => start(true)}>Try again</Button>
        </Notice>
      );
    case "sign-in-failed":
      return (
        <Notice title="Signing in did not work">
          <p className="text-slate-600">
            You came back without a session. Check that your browser accepts cookies from this site.
          </p>
          <Button onClick={() => window.location.reload()}>Try again</Button>
        </Notice>
      );
    case "signed-out":
      return (
        <Notice title="You are signed out">
          <Button look="primary" onClick={() => goToLogin()}>
            Sign in
          </Button>
        </Notice>
      );
    case "ready":
      return <SignedIn config={config} session={session} />;
  }
}

function SignedIn({ config, session }: { config: RuntimeConfig; session: AuthSession }) {
  const [queryClient] = useState(createQueryClient);
  const [router] = useState(() => createBrowserRouter(routes));
  const [socket] = useState(() => new ChatSocket(socketUrl(config.apiBaseUrl), session));
  useEffect(() => {
    socket.start();
    return () => socket.stop();
  }, [socket]);
  return (
    <SessionContext value={session}>
      <ApiProvider baseUrl={config.apiBaseUrl}>
        <SocketContext value={socket}>
          <QueryClientProvider client={queryClient}>
            <RouterProvider router={router} />
            <Toaster />
          </QueryClientProvider>
        </SocketContext>
      </ApiProvider>
    </SessionContext>
  );
}

function socketUrl(apiBaseUrl: string): string {
  const url = new URL("/ws/chat", new URL(apiBaseUrl, window.location.origin));
  url.protocol = url.protocol === "https:" ? "wss:" : "ws:";
  return url.href;
}
