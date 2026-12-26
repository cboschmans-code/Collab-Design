import { unwrap } from "@/shared/api";

/** The state of a canvas from a call with `parseAs: "arrayBuffer"`, which the client types as text. */
export const stateBytes = async (call: Parameters<typeof unwrap<unknown>>[0]) =>
  new Uint8Array((await unwrap(call)) as ArrayBuffer);
