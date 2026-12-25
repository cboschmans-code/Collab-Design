import { createApiClients } from "@collab/api-client";
import { type ReactNode, useState } from "react";
import { ApiContext } from "./context";

export function ApiProvider({ baseUrl, children }: { baseUrl: string; children: ReactNode }) {
  const [clients] = useState(() => createApiClients({ baseUrl }));
  return <ApiContext value={clients}>{children}</ApiContext>;
}
