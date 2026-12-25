import type { ApiClients } from "@collab/api-client";
import { createContext, use } from "react";

export const ApiContext = createContext<ApiClients | null>(null);

export function useApi(): ApiClients {
  const clients = use(ApiContext);
  if (!clients) throw new Error("useApi needs an ApiProvider above it");
  return clients;
}
