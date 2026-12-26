/** What the server answered instead of what we asked for (RFC 9457). */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fields: { field: string; code: string }[];

  constructor(status: number, problem: unknown) {
    const { code, errors } = (typeof problem === "object" && problem ? problem : {}) as {
      code?: string;
      errors?: { field: string; code: string }[];
    };
    super(`HTTP ${status} ${code ?? ""}`.trim());
    this.status = status;
    this.code = code ?? "UNKNOWN";
    this.fields = errors ?? [];
  }
}

/** The data of a call, or an `ApiError`. */
export async function unwrap<T>(
  call: Promise<{ data?: T | undefined; error?: unknown; response: Response }>,
): Promise<T> {
  const { data, error, response } = await call;
  if (!response.ok) throw new ApiError(response.status, error);
  return data as T;
}

const TEXTS: Record<string, string> = {
  ATTACHMENT_NOT_ALLOWED: "This attachment cannot be used here.",
  CHANNEL_ARCHIVED: "This channel is archived.",
  CHANNEL_NAME_TAKEN: "There is already a channel with this name.",
  CHANNEL_NOT_FOUND: "This channel does not exist, or you cannot see it.",
  EDIT_WINDOW_CLOSED: "Messages can only be edited for 24 hours.",
  INVALID_CHANNEL_NAME: "Use 1 to 80 characters: a–z, 0–9, - and _.",
  INVALID_DM_MEMBERS: "Choose 1 to 8 people.",
  INVALID_EMAIL: "This is not an email address.",
  INVALID_SLUG: "Use 3 to 40 characters: a–z, 0–9 and hyphens.",
  INVALID_TEXT: "This message is empty or too long.",
  INVALID_TOPIC: "Use at most 250 characters.",
  INVALID_WORKSPACE_NAME: "Use 1 to 80 characters.",
  LAST_CHANNEL_OWNER: "Make someone else an owner of this channel first.",
  MESSAGE_DELETED: "This message was deleted.",
  NOT_PERMITTED: "You are not allowed to do this.",
  RATE_LIMITED: "That was a bit fast. Try again in a moment.",
  SLUG_TAKEN: "This address is taken.",
  TIMEOUT: "The server did not answer.",
};

/** What to tell the user about an error, from an `ApiError` or a bare code. */
export function errorText(error: unknown): string {
  const code = typeof error === "string" ? error : error instanceof ApiError ? error.code : "";
  const field = error instanceof ApiError ? error.fields[0]?.code : undefined;
  return (
    TEXTS[field ?? ""] ??
    TEXTS[code] ??
    "Something went wrong. Check your connection and try again."
  );
}
