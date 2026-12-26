import type { ApiClients, Asset, AssetOwnerType } from "@collab/api-client";
import { ApiError, unwrap } from "@/shared/api";

const MAX_BYTES = 104_857_600; // what the server accepts
const POLL_MS = 1_000;
const MAX_POLLS = 60;
const COMPLETE_ATTEMPTS = 3;

/** What a file belongs to. That decides who may see it. */
export interface FileOwner {
  workspaceId: string;
  ownerType: AssetOwnerType;
  ownerId: string;
}

export interface UploadProgress {
  signal?: AbortSignal;
  /** From 0 to 1. */
  onProgress?: (part: number) => void;
  /** The file has arrived, and is checked for viruses now. */
  onStored?: (assetId: string) => void;
}

/** Uploads a file and waits until it has been checked. Rejects with an `ApiError`. */
export async function uploadFile(
  api: ApiClients,
  owner: FileOwner,
  file: File,
  { signal, onProgress, onStored }: UploadProgress = {},
): Promise<Asset> {
  if (file.size === 0) throw failure("EMPTY_FILE");
  if (file.size > MAX_BYTES) throw failure("FILE_TOO_BIG");
  const ticket = await unwrap(
    api.assets.POST("/api/v1/assets/uploads", {
      body: {
        ...owner,
        fileName: file.name,
        contentType: file.type || "application/octet-stream",
        sizeBytes: file.size,
      },
      ...(signal && { signal }),
    }),
  );
  await put(ticket.uploadUrl, ticket.headers, file, onProgress, signal);
  await complete(api, ticket.assetId, signal);
  onStored?.(ticket.assetId);
  return checked(api, ticket.assetId, signal);
}

function failure(code: string): ApiError {
  return new ApiError(0, { code });
}

/** Straight to storage. With XMLHttpRequest, because `fetch` does not tell how far it is. */
function put(
  url: string,
  headers: Record<string, string>,
  file: File,
  onProgress?: (part: number) => void,
  signal?: AbortSignal,
): Promise<void> {
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest();
    request.open("PUT", url);
    for (const [name, value] of Object.entries(headers)) request.setRequestHeader(name, value);
    request.upload.onprogress = ({ loaded, total }) => onProgress?.(total ? loaded / total : 0);
    request.onload = () =>
      request.status >= 200 && request.status < 300 ? resolve() : reject(failure("STORAGE_FAILED"));
    request.onerror = () => reject(failure("STORAGE_FAILED"));
    request.onabort = () => reject(aborted());
    if (signal?.aborted) return reject(aborted());
    signal?.addEventListener("abort", () => request.abort(), { once: true });
    request.send(file);
  });
}

const aborted = () => new DOMException("The upload was cancelled", "AbortError");

/** Can be repeated, and has to be when storage is away for a moment. */
async function complete(api: ApiClients, id: string, signal?: AbortSignal) {
  for (let attempt = 1; ; attempt++) {
    try {
      await unwrap(
        api.assets.POST("/api/v1/assets/{id}/complete", {
          params: { path: { id } },
          ...(signal && { signal }),
        }),
      );
      return;
    } catch (error) {
      const temporary = !(error instanceof ApiError) || error.status >= 500;
      if (signal?.aborted || !temporary || attempt === COMPLETE_ATTEMPTS) throw error;
      await sleep(attempt * POLL_MS, signal);
    }
  }
}

async function checked(api: ApiClients, id: string, signal?: AbortSignal): Promise<Asset> {
  for (let poll = 0; poll < MAX_POLLS; poll++) {
    await sleep(POLL_MS, signal);
    let asset: Asset;
    try {
      asset = await unwrap(
        api.assets.GET("/api/v1/assets/{id}", {
          params: { path: { id } },
          ...(signal && { signal }),
        }),
      );
    } catch (error) {
      if (signal?.aborted || (error instanceof ApiError && error.status === 404)) throw error;
      continue; // no connection for a moment
    }
    if (asset.status === "READY") return asset;
    if (asset.status === "QUARANTINED") throw failure("FILE_INFECTED");
    if (asset.status !== "SCANNING") throw failure("FILE_FAILED");
  }
  throw failure("FILE_FAILED");
}

function sleep(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) return reject(aborted());
    const stop = () => {
      clearTimeout(timer);
      reject(aborted());
    };
    const timer = setTimeout(() => {
      signal?.removeEventListener("abort", stop);
      resolve();
    }, ms);
    signal?.addEventListener("abort", stop, { once: true });
  });
}
