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
  ASSET_NOT_FOUND: "This file does not exist any more.",
  ASSET_NOT_READY: "This file is not ready yet.",
  ATTACHMENT_NOT_ALLOWED: "This attachment cannot be used here.",
  CHANNEL_ARCHIVED: "This channel is archived.",
  CHANNEL_NAME_TAKEN: "There is already a channel with this name.",
  CHANNEL_NOT_FOUND: "This channel does not exist, or you cannot see it.",
  COMMENT_NOT_FOUND: "This comment does not exist any more.",
  DOCUMENT_NOT_FOUND: "This canvas does not exist, or you cannot see it.",
  EDIT_WINDOW_CLOSED: "Messages can only be edited for 24 hours.",
  EMAIL_IN_USE: "Someone else uses this email address.",
  EMPTY_FILE: "This file is empty.",
  FILE_FAILED: "This file could not be checked. Try again.",
  FILE_INFECTED: "This file has a virus.",
  FILE_TOO_BIG: "Files can be at most 100 MB.",
  GUEST_CANNOT_OWN: "Guests cannot own a canvas.",
  INVALID_CHANNEL_NAME: "Use 1 to 80 characters: a–z, 0–9, - and _.",
  INVALID_COMMENT: "Use 1 to 5,000 characters.",
  INVALID_DISPLAY_NAME: "Use 1 to 80 characters.",
  INVALID_DM_MEMBERS: "Choose 1 to 8 people.",
  INVALID_EMAIL: "This is not an email address.",
  INVALID_LEGAL_HOLD_REASON: "Give a reason of at most 500 characters.",
  INVALID_QUIET_HOURS: "Give a start and an end that differ.",
  INVALID_SEARCH_QUERY: "Search for 1 to 200 characters.",
  INVALID_SLUG: "Use 3 to 40 characters: a–z, 0–9 and hyphens.",
  INVALID_TEXT: "This message is empty or too long.",
  INVALID_TIMEZONE: "This time zone is not known.",
  INVALID_TITLE: "Use 1 to 120 characters.",
  INVALID_TOPIC: "Use at most 250 characters.",
  INVALID_VERSION_NAME: "Use 1 to 80 characters.",
  INVALID_WORKSPACE_NAME: "Use 1 to 80 characters.",
  LAST_CHANNEL_OWNER: "Make someone else an owner of this channel first.",
  LAST_OWNER: "Make someone else an owner first.",
  MESSAGE_DELETED: "This message was deleted.",
  NOT_PERMITTED: "You are not allowed to do this.",
  QUOTA_EXCEEDED: "This workspace has no room left for files.",
  RATE_LIMITED: "That was a bit fast. Try again in a moment.",
  SLUG_TAKEN: "This address is taken.",
  STORAGE_FAILED: "The upload did not work. Try again.",
  SUBJECT_NOT_FOUND: "This person or channel is not here any more.",
  THREAD_RESOLVED: "This was resolved in the meantime. Reopen it to reply.",
  TIMEOUT: "The server did not answer.",
  TOO_MANY_GRANTS: "This canvas is shared with too many people and channels already.",
  VERSION_NOT_FOUND: "This version is not kept any more.",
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
