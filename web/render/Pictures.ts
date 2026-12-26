import type { PlainNode } from "@collab/canvas-model";
import { ImageSource, Texture } from "pixi.js";
import type { Textures } from "@/features/canvas/scene/SceneGraph";

const AT_ONCE = 4;
const MAX_SIDE = 4_096;

/** Storage did not answer, so the picture may be there the next time. */
export class PictureUnavailable extends Error {}

/** The pictures on a page. One that is gone or cannot be read stays a grey area, as in the editor. */
export class Pictures implements Textures {
  readonly #textures = new Map<string, Texture>();

  readonly get = (assetId: string): Texture | null => this.#textures.get(assetId) ?? null;

  /** Loads them no larger than they are drawn: photos take a lot of memory. */
  async load(nodes: readonly PlainNode[], zoom: number) {
    const sides = new Map<string, number>();
    for (const node of nodes) {
      if (node.type !== "image" || !node.assetId) continue;
      // Twice, because a picture that covers its node is larger than the node.
      const side = Math.ceil(2 * zoom * Math.max(node.width, node.height, 1));
      sides.set(node.assetId, Math.min(Math.max(side, sides.get(node.assetId) ?? 0), MAX_SIDE));
    }
    const waiting = [...sides];
    const loadNext = async () => {
      for (let next = waiting.pop(); next; next = waiting.pop()) {
        const picture = await read(...next);
        if (!picture) continue;
        const source = new ImageSource({ resource: picture, autoGenerateMipmaps: true });
        this.#textures.set(next[0], new Texture({ source }));
      }
    };
    await Promise.all(Array.from({ length: AT_ONCE }, loadNext));
    return [...this.#textures.keys()];
  }
}

async function read(assetId: string, maxSide: number): Promise<ImageBitmap | null> {
  const response = await fetch(`/pictures/${encodeURIComponent(assetId)}`);
  if (response.status === 404) return null;
  if (!response.ok) throw new PictureUnavailable(`HTTP ${response.status}`);
  const original = await createImageBitmap(await response.blob()).catch(() => null);
  if (!original) return null;
  const shrink = maxSide / Math.max(original.width, original.height);
  if (shrink >= 1) return original;
  const smaller = await createImageBitmap(original, {
    resizeWidth: Math.max(Math.round(original.width * shrink), 1),
    resizeHeight: Math.max(Math.round(original.height * shrink), 1),
    resizeQuality: "high",
  });
  original.close();
  return smaller;
}
