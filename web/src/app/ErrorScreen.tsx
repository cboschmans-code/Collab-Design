import { useEffect } from "react";
import { useRouteError } from "react-router";
import { reportError } from "@/shared/telemetry";

export function ErrorScreen() {
  const error = useRouteError();
  useEffect(() => reportError(error), [error]);
  return (
    <main className="p-6">
      <h1 className="text-xl font-semibold">Something went wrong</h1>
      <p className="mt-2 text-slate-600">Reload the page to try again.</p>
    </main>
  );
}
