import type { ApiClients } from "@collab/api-client";
import { ImageSource, Texture } from "pixi.js";
import { unwrap } from "@/shared/api";

type Quality = "thumbnail" | "original";

const RETRY_MS = 15_000;
/** An original is loaded once for a closer look, and is much larger. */
const ORIGINAL_FROM_ZOOM = 2;

/** Pictures from storage, as textures. Loads each one once, when it is first drawn. */
export class ImageStore {
  readonly #api: ApiClients;
  readonly #textures = new Map<string, Texture>();
  readonly #busy = new Set<string>();
  readonly #abort = new AbortController();
  /** A picture has arrived. */
  onLoaded: (assetId: string) => void = () => undefined;

  constructor(api: ApiClients) {
    this.#api = api;
  }

  /** The best that is here now. Asks for a better one when that would show. */
  get(assetId: string, zoom: number): Texture | null {
    const wanted: Quality = zoom > ORIGINAL_FROM_ZOOM ? "original" : "thumbnail";
    const best = this.#textures.get(`${assetId} ${wanted}`);
    if (best) return best;
    this.#load(assetId, wanted);
    return (
      this.#textures.get(`${assetId} original`) ??
      this.#textures.get(`${assetId} thumbnail`) ??
      null
    );
  }

  destroy() {
    this.#abort.abort();
    for (const it of this.#textures.values()) it.destroy(true);
    this.#textures.clear();
  }

  #load(assetId: string, quality: Quality) {
    const key = `${assetId} ${quality}`;
    if (!assetId || this.#busy.has(key)) return;
    this.#busy.add(key);
    this.#fetch(assetId, quality).then(
      (texture) => {
        if (this.#abort.signal.aborted) return texture.destroy(true);
        this.#textures.set(key, texture);
        this.#busy.delete(key);
        this.onLoaded(assetId);
      },
      () => {
        // Not allowed, gone, or no connection. The next time it is drawn after a while, try again.
        setTimeout(() => this.#busy.delete(key), RETRY_MS);
      },
    );
  }

  async #fetch(assetId: string, quality: Quality): Promise<Texture> {
    const { signal } = this.#abort;
    const path = { id: assetId };
    const { url } = await unwrap(
      quality === "original"
        ? this.#api.assets.GET("/api/v1/assets/{id}/download", {
            params: { path, query: { redirect: false } },
            signal,
          })
        : this.#api.assets.GET("/api/v1/assets/{id}/thumbnail", {
            params: { path, query: { size: 1024, redirect: false } },
            signal,
          }),
    );
    const response = await fetch(url, { signal });
    if (!response.ok) throw new Error(`picture: HTTP ${response.status}`);
    const resource = await createImageBitmap(await response.blob());
    return new Texture({ source: new ImageSource({ resource, autoGenerateMipmaps: true }) });
  }
}
