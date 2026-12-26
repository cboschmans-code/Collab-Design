import type { ApiClients } from "@collab/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useCallback } from "react";
import { create } from "zustand";
import { ApiError, unwrap, useApi } from "@/shared/api";
import { assetsKeys } from "@/shared/assets";
import { uuid7 } from "@/shared/lib";
import { toast } from "@/shared/ui";
import { type FileOwner, uploadFile } from "./uploadFile";

/** A file that waits in a composer until its message is sent. */
export interface Upload {
  key: string;
  name: string;
  size: number;
  state: "uploading" | "checking" | "ready" | "failed";
  /** From 0 to 1, while uploading. */
  progress: number;
  assetId?: string;
  error?: unknown;
}

const MAX_FILES = 20; // per message
const DISCARD_ATTEMPTS = 20;
const DISCARD_MS = 3_000;

/** Per place where one writes: a channel or a thread. They stay when the user looks elsewhere. */
const useUploadStore = create<Record<string, Upload[]>>(() => ({}));
const running = new Map<string, AbortController>();
const NONE: Upload[] = [];

export function useUploads(place: string): Upload[] {
  return useUploadStore((it) => it[place] ?? NONE);
}

function change(place: string, key: string, values: Partial<Upload>) {
  useUploadStore.setState((all) => ({
    [place]: (all[place] ?? []).map((it) => (it.key === key ? { ...it, ...values } : it)),
  }));
}

/** Their message was sent, so the files belong to that now. */
export function clearUploads(place: string) {
  useUploadStore.setState({ [place]: [] });
}

/** Returns what adds files to a place, and what removes one again. */
export function useAttach(place: string, { workspaceId, ownerType, ownerId }: FileOwner) {
  const api = useApi();
  const queryClient = useQueryClient();

  const attach = useCallback(
    (files: File[]) => {
      const room = MAX_FILES - (useUploadStore.getState()[place]?.length ?? 0);
      if (files.length > room) toast(`A message can have at most ${MAX_FILES} files.`);
      for (const file of files.slice(0, room)) {
        const upload: Upload = {
          key: uuid7(),
          name: file.name,
          size: file.size,
          state: "uploading",
          progress: 0,
        };
        useUploadStore.setState((all) => ({ [place]: [...(all[place] ?? []), upload] }));
        const abort = new AbortController();
        running.set(upload.key, abort);
        uploadFile(api, { workspaceId, ownerType, ownerId }, file, {
          signal: abort.signal,
          onProgress: (progress) => change(place, upload.key, { progress }),
          onStored: (assetId) => change(place, upload.key, { state: "checking", assetId }),
        })
          .then(
            (asset) => {
              queryClient.setQueryData(assetsKeys.byId(asset.id), asset);
              change(place, upload.key, { state: "ready" });
            },
            (error: unknown) => {
              if (!abort.signal.aborted) change(place, upload.key, { state: "failed", error });
            },
          )
          .finally(() => running.delete(upload.key));
      }
    },
    [api, queryClient, place, workspaceId, ownerType, ownerId],
  );

  const remove = useCallback(
    (upload: Upload) => {
      running.get(upload.key)?.abort();
      useUploadStore.setState((all) => ({
        [place]: (all[place] ?? []).filter((it) => it.key !== upload.key),
      }));
      if (upload.assetId) void discard(api, upload.assetId);
    },
    [api, place],
  );

  return { attach, remove };
}

/** Nobody will ever see this file in a message. It can only be deleted once it was checked. */
async function discard(api: ApiClients, id: string) {
  for (let attempt = 0; attempt < DISCARD_ATTEMPTS; attempt++) {
    try {
      await unwrap(api.assets.DELETE("/api/v1/assets/{id}", { params: { path: { id } } }));
      return;
    } catch (error) {
      if (error instanceof ApiError && error.status !== 409 && error.status < 500) return;
      await new Promise((resolve) => setTimeout(resolve, DISCARD_MS));
    }
  }
}
