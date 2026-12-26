import type { CloseCode } from "./closeCodes.js";

/**
 * Ends or refuses a connection. It has no message on purpose: Hocuspocus prints errors that have one,
 * and this is not a fault.
 */
export class Refusal extends Error {
  constructor(
    readonly code: CloseCode,
    /** Reaches the client, so that it can tell two refusals with the same code apart. */
    readonly reason: string = String(code),
  ) {
    super("");
  }
}
