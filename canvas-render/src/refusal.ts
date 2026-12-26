import type { RenderFailure } from "@collab/web/render";

type Code = RenderFailure | "INVALID_REQUEST" | "REQUEST_TOO_LARGE" | "BUSY" | "TIMEOUT";

/** After a 422 the Worker does not try again: that is only for what can never be drawn. */
const STATUS: Record<Code, number> = {
  INVALID_REQUEST: 400,
  REQUEST_TOO_LARGE: 413,
  UNREADABLE_SNAPSHOT: 422,
  PAGE_NOT_FOUND: 422,
  PICTURE_UNAVAILABLE: 502,
  BUSY: 503,
  TIMEOUT: 504,
};

/** Why there is no picture, for who asked for it. */
export class Refusal extends Error {
  readonly status: number;

  constructor(
    readonly code: Code,
    detail?: string,
  ) {
    super(detail ? `${code}: ${detail}` : code);
    this.status = STATUS[code];
  }
}
