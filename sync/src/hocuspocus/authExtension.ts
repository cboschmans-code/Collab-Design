import type { Extension } from "@hocuspocus/server";

/**
 * Refuses every connection. Token verification and the access check against the Canvas module come
 * with the co-editing trial; until then an open socket would let anyone edit anything.
 */
export const refuseEveryone: Extension = {
  extensionName: "refuse-everyone",
  onAuthenticate: () => Promise.reject(new Error("Canvas sync has no authentication yet")),
};
