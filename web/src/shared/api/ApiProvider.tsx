import { createApiClients } from "@collab/api-client";
import { type ReactNode, useState } from "react";
import { useSession } from "../auth";
import { authorizedFetch } from "./authorizedFetch";
import { ApiContext } from "./context";

export function ApiProvider({ baseUrl, children }: { baseUrl: string; children: ReactNode }) {
  const session = useSession();
  const [clients] = useState(() => createApiClients({ baseUrl, fetch: authorizedFetch(session) }));
  return <ApiContext value={clients}>{children}</ApiContext>;
}
