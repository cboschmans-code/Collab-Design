import { ApiError } from "../api/errors";

export interface ErrorReport {
  type: string;
  /** Only of our own errors about the API: a code. */
  code: string | undefined;
  stack: string;
}

const MAX_STACK = 4_000;
/** A place in the code, as Chrome and as Firefox and Safari write it. */
const PLACE = /^\s*at .*:\d+:\d+\)?$|^[^\s]*@.*:\d+:\d+$/;

/**
 * The kind of an error and where it happened. Not its message: browsers quote what they were working
 * on, such as `"see you at 5" is not valid JSON`, and people's messages must not leave the app.
 */
export function describeError(error: unknown): ErrorReport {
  if (!(error instanceof Error)) return { type: typeof error, code: undefined, stack: "" };
  const places = (error.stack ?? "").split("\n").filter((it) => PLACE.test(it));
  return {
    type: error.name,
    code: error instanceof ApiError ? `${error.status} ${error.code}` : undefined,
    stack: places
      .map((it) => it.trim())
      .join("\n")
      .slice(0, MAX_STACK),
  };
}
