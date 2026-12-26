import { create } from "zustand";

interface Gone {
  /** Names of workspaces that were deleted while this page was open, by their address. */
  names: Record<string, string>;
}

export const useGone = create<Gone>(() => ({ names: {} }));
