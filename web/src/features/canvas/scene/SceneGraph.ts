import {
  type Box,
  connectorPath,
  type NodeChanges,
  overlaps,
  type PlainNode,
} from "@collab/canvas-model";
import { Container, Graphics, Text, type Texture } from "pixi.js";
import { pageBox } from "../interaction/hitTest";
import type { DocumentView } from "../session/DocumentView";
import type { TextFonts } from "./fonts";
import { type Body, createBody, drawBody, drawMask, place } from "./renderers";

interface Item {
  container: Container;
  body: Body;
  /** What is in a frame. Made when there is something. */
  inside: Container | null;
  mask: Graphics | null;
  box: Box | null;
}

export interface Textures {
  get(assetId: string, zoom: number): Texture | null;
}

const MAX_TEXT_SCALE = 8;

/**
 * Keeps Pixi objects like the nodes of one page. `invalidate` says what changed, and `update` draws it
 * once per frame, however many changes there were.
 */
export class SceneGraph {
  readonly root = new Container();
  readonly #view: DocumentView;
  readonly #textures: Textures;
  readonly #fonts: TextFonts;
  readonly #items = new Map<string, Item>();
  readonly #dirty = new Set<string>();
  #pageId: string | null = null;
  #isAllDirty = true;
  #areBoxesDirty = true;
  #preview: ReadonlyMap<string, NodeChanges> = new Map();
  #editing: string | null = null;

  constructor(view: DocumentView, textures: Textures, fonts: TextFonts) {
    this.#view = view;
    this.#textures = textures;
    this.#fonts = fonts;
  }

  /** A node as it looks now, during a drag as well. */
  readonly node = (id: string): PlainNode | undefined => {
    const node = this.#view.node(id);
    const changes = this.#preview.get(id);
    return node && changes ? ({ ...node, ...changes } as PlainNode) : node;
  };

  showPage(pageId: string | null) {
    if (pageId === this.#pageId) return;
    this.#pageId = pageId;
    this.#isAllDirty = true;
  }

  invalidate(ids: Iterable<string>) {
    for (const id of ids) this.#dirty.add(id);
  }

  invalidateAsset(assetId: string) {
    for (const id of this.#items.keys()) {
      const node = this.#view.node(id);
      if (node?.type === "image" && node.assetId === assetId) this.#dirty.add(id);
    }
  }

  /** Nodes that look different for now, such as during a drag. */
  setPreview(preview: ReadonlyMap<string, NodeChanges>) {
    if (preview === this.#preview) return;
    this.invalidate(this.#preview.keys());
    this.#preview = preview;
    this.invalidate(preview.keys());
  }

  /** This text is not drawn: a field on top of the canvas shows it. */
  setEditing(id: string | null) {
    if (id === this.#editing) return;
    if (this.#editing) this.#dirty.add(this.#editing);
    this.#editing = id;
    if (id) this.#dirty.add(id);
  }

  /** Draws what changed. Returns whether anything did. */
  update(zoom: number): boolean {
    if (!this.#isAllDirty && this.#dirty.size === 0) return false;
    const tree = this.#view.tree(this.#pageId ?? "");
    const ids = this.#isAllDirty ? new Set(tree.all.map((it) => it.id)) : this.#dirty;
    if (this.#isAllDirty) {
      for (const id of [...this.#items.keys()]) if (!ids.has(id)) this.#remove(id);
    }
    for (const id of ids) {
      const node = this.node(id);
      if (node && node.pageId === this.#pageId) this.#draw(node, zoom);
      else this.#remove(id);
    }
    // A line follows the nodes it hangs on, and whatever those are in.
    for (const it of tree.all) {
      const node = it.type === "connector" && !ids.has(it.id) ? this.node(it.id) : undefined;
      if (node) this.#draw(node, zoom);
    }
    for (const [parentId, children] of tree.children) this.#stack(parentId, children);
    this.#dirty.clear();
    this.#isAllDirty = false;
    this.#areBoxesDirty = true;
    return true;
  }

  /** Leaves out what is not on the screen. */
  cull(visible: Box, zoom: number, density: number) {
    for (const [id, item] of this.#items) {
      const node = this.node(id);
      if (!node) continue;
      if (this.#areBoxesDirty) item.box = pageBox(node, this.node);
      const isVisible = item.box !== null && overlaps(grown(item.box, node), visible);
      item.body.visible = isVisible && id !== this.#editing;
      if (!isVisible) continue;
      if (item.body instanceof Text) {
        // Text is a picture of the text, so it needs more pixels when one zooms in.
        const scale = 2 ** Math.ceil(Math.log2(Math.max(zoom, 1)));
        const resolution = density * Math.min(scale, MAX_TEXT_SCALE);
        if (item.body.resolution !== resolution) item.body.resolution = resolution;
      } else if (node.type === "image") this.#textures.get(node.assetId, zoom);
    }
    this.#areBoxesDirty = false;
  }

  /** What is on the page, for whoever tests it. */
  get size() {
    return this.#items.size;
  }

  container(id: string): Container | undefined {
    return this.#items.get(id)?.container;
  }

  #draw(node: PlainNode, zoom: number) {
    let item = this.#items.get(node.id);
    if (!item) {
      const body = createBody(node);
      const container = new Container({ children: [body] });
      item = { container, body, inside: null, mask: null, box: null };
      this.#items.set(node.id, item);
    }
    place(item.container, node);
    drawBody(item.body, node, {
      path: node.type === "connector" ? connectorPath(node, this.node) : null,
      texture: node.type === "image" ? this.#textures.get(node.assetId, zoom) : null,
      fonts: this.#fonts,
    });
    if (item.inside) this.#clip(item, node);
  }

  #clip(item: Item, node: PlainNode) {
    if (!item.inside) return;
    if (node.type === "frame" && node.clipContent) {
      if (!item.mask) {
        item.mask = new Graphics();
        item.container.addChild(item.mask);
        item.inside.mask = item.mask;
      }
      drawMask(item.mask, node);
    } else if (item.mask) {
      item.inside.mask = null;
      item.mask.destroy();
      item.mask = null;
    }
  }

  #stack(parentId: string | null, children: readonly PlainNode[]) {
    let holder = this.root;
    if (parentId !== null) {
      const item = this.#items.get(parentId);
      const node = this.node(parentId);
      if (!item || !node) return;
      if (!item.inside) {
        item.inside = new Container();
        item.container.addChild(item.inside);
        this.#clip(item, node);
      }
      holder = item.inside;
    }
    const wanted = children.flatMap((it) => this.#items.get(it.id)?.container ?? []);
    const isRight =
      holder.children.length === wanted.length &&
      wanted.every((it, i) => holder.children[i] === it);
    if (isRight) return;
    holder.removeChildren();
    if (wanted.length > 0) holder.addChild(...wanted);
  }

  #remove(id: string) {
    const item = this.#items.get(id);
    if (!item) return;
    this.#items.delete(id);
    // What was in it may have moved out, and is drawn elsewhere.
    item.inside?.removeChildren();
    item.container.removeFromParent();
    item.container.destroy({ children: true });
  }

  destroy() {
    for (const id of [...this.#items.keys()]) this.#remove(id);
    this.root.destroy();
  }
}

/** Borders and arrows stick out a little. */
function grown(box: Box, { style: { strokeWidth = 1 } }: PlainNode): Box {
  const by = strokeWidth * 2 + 10;
  return {
    x: box.x - by,
    y: box.y - by,
    width: box.width + 2 * by,
    height: box.height + 2 * by,
  };
}
