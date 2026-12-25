import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useState } from "react";
import { createBrowserRouter, RouterProvider } from "react-router";
import { ApiProvider } from "@/shared/api";
import type { RuntimeConfig } from "./config";
import { routes } from "./routes";

export function App({ config }: { config: RuntimeConfig }) {
  const [queryClient] = useState(() => new QueryClient());
  const [router] = useState(() => createBrowserRouter(routes));
  return (
    <ApiProvider baseUrl={config.apiBaseUrl}>
      <QueryClientProvider client={queryClient}>
        <RouterProvider router={router} />
      </QueryClientProvider>
    </ApiProvider>
  );
}
