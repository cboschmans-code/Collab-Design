import { QueryClient } from "@tanstack/react-query";
import { SignedOutError } from "../auth";
import { ApiError } from "./errors";

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        // Live events keep the data fresh; what is asked again after a reconnect is marked stale.
        staleTime: 60_000,
        retry: (count, error) => {
          const ours = error instanceof ApiError && error.status < 500 && error.status !== 429;
          return !ours && !(error instanceof SignedOutError) && count < 3;
        },
      },
    },
  });
}
