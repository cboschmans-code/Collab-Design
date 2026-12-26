import type { ApiClients } from "@collab/api-client";
import { type Box, moved, type NodeChanges, type Point, union } from "@collab/canvas-model";
// The Content Security Policy forbids `eval`, which Pixi otherwise uses to set up its shaders.
import "pixi.js/unsafe-eval";
import { Application } from "pixi.js";
import { createStore } from "zustand/vanilla";
import { type EditorStore, isPanning, openPage } from "../editorState";
import { pageBox } from "../interaction/hitTest";
import type { CanvasSession } from "../session/CanvasSession";
import { Decorations } from "./Decorations";
import { Fonts } from "./fonts";
import { ImageStore } from "./ImageStore";
import { SceneGraph } from "./SceneGraph";
import { Viewport } from "./Viewport";

/** Where the page is on the screen, for what lies on top of the canvas. */
export interface Camera {
  /** The top left corner of the screen, on the page. */
  x: number;
  y: number;
  zoom: number;
}

interface Parts {
  session: CanvasSession;
  editor: EditorStore;
  api: ApiClients;
}

/** The canvas itself. Draws only when something changed, so that a page at rest costs nothing. */
export class CanvasStage {
  readonly camera = createStore<Camera>(() => ({ x: 0, y: 0, zoom: 1 }));
  readonly viewport: Viewport;
  readonly #app: Application;
  readonly #parts: Parts;
  readonly #scene: SceneGraph;
  readonly #images: ImageStore;
  readonly #fonts = new Fonts();
  readonly #decorations = new Decorations();
  readonly #stops: (() => void)[] = [];
  #frame = 0;
  #now = 0;
  #needsDrawing = true;
  #isMoved = true;
  #placedPage: string | null = null;

  static async open(host: HTMLElement, parts: Parts): Promise<CanvasStage> {
    const app = new Application();
    await app.init({
      autoStart: false,
      preference: "webgl",
      antialias: true,
      autoDensity: true,
      resolution: window.devicePixelRatio,
      backgroundAlpha: 0,
      width: Math.max(host.clientWidth, 1),
      height: Math.max(host.clientHeight, 1),
    });
    return new CanvasStage(app, host, parts);
  }

  private constructor(app: Application, host: HTMLElement, parts: Parts) {
    this.#app = app;
    this.#parts = parts;
    const { session, editor, api } = parts;
    this.#images = new ImageStore(api);
    this.#scene = new SceneGraph(session.view, this.#images, this.#fonts);
    this.viewport = new Viewport(app.renderer.events);
    this.viewport.container.addChild(this.#scene.root);
    app.stage.addChild(this.viewport.container, this.#decorations.graphics);
    host.prepend(app.canvas);

    this.#images.onLoaded = (assetId) => {
      this.#scene.invalidateAsset(assetId);
      this.#needsDrawing = true;
    };
    this.#fonts.onLoaded = (nodeId) => {
      this.#scene.invalidate([nodeId]);
      this.#needsDrawing = true;
    };
    this.viewport.onMoved(() => editor.setState({ following: null }));
    const sizes = new ResizeObserver(() => {
      if (host.clientWidth === 0 || host.clientHeight === 0) return;
      app.renderer.resize(host.clientWidth, host.clientHeight);
      this.viewport.resize(host.clientWidth, host.clientHeight);
      this.#needsDrawing = true;
    });
    sizes.observe(host);
    this.#stops.push(
      session.peers.subscribe(() => {
        this.#follow();
        this.#needsDrawing = true;
      }),
      () => sizes.disconnect(),
      session.view.subscribe((changed) => {
        this.#scene.invalidate(changed);
        this.#needsDrawing = true;
      }),
      session.state.subscribe(() => {
        this.#needsDrawing = true;
      }),
      editor.subscribe((state, before) => {
        this.viewport.isPanning = isPanning(state);
        if (state.selection !== before.selection)
          session.presence.send({ selection: [...state.selection] });
        if (state.following !== before.following) this.#follow();
        this.#needsDrawing = true;
      }),
    );
    this.viewport.resize(host.clientWidth, host.clientHeight);
    this.viewport.isPanning = isPanning(editor.getState());
    this.#frame = requestAnimationFrame(this.#tick);
  }

  get canvas(): HTMLCanvasElement {
    return this.#app.canvas;
  }

  /** A point of the page, from where the pointer is in the window. */
  pointAt({ clientX, clientY }: { clientX: number; clientY: number }): Point {
    const { left, top } = this.canvas.getBoundingClientRect();
    return this.viewport.toPage({ x: clientX - left, y: clientY - top });
  }

  zoomBy(factor: number) {
    this.show(this.viewport.center, this.viewport.zoom * factor);
  }

  show(center: Point, zoom?: number) {
    this.#parts.editor.setState({ following: null });
    this.viewport.show(center, zoom);
  }

  /** Goes to a place, also on another page. */
  goTo(pageId: string, at: Point) {
    openPage(this.#parts.editor, pageId);
    this.#placedPage = pageId;
    this.show(at);
  }

  /** Everything on the page, or some nodes of it. */
  fit(ids?: readonly string[]) {
    const box = this.#boxOf(ids);
    if (box) this.viewport.fit(box);
    else this.viewport.show({ x: 0, y: 0 }, 1);
  }

  destroy() {
    cancelAnimationFrame(this.#frame);
    for (const stop of this.#stops) stop();
    this.#images.destroy();
    this.#scene.destroy();
    this.#app.destroy({ removeView: true }, { children: true });
  }

  #boxOf(ids?: readonly string[]): Box | null {
    const { view } = this.#parts.session;
    const { pageId } = this.#parts.editor.getState();
    const nodes = ids
      ? ids.map(view.node).filter((it) => it !== undefined)
      : view.tree(pageId ?? "").all;
    return union(nodes.map((it) => pageBox(it, view.node)).filter((it) => it !== null));
  }

  readonly #tick = (now: number) => {
    this.#frame = requestAnimationFrame(this.#tick);
    const { editor, session } = this.#parts;
    const state = editor.getState();
    this.#scene.showPage(state.pageId);
    if (state.pageId !== this.#placedPage) {
      this.#placedPage = state.pageId;
      // Whoever we follow has a view of the page already.
      if (state.following === null)
        this.fit(state.selection.length > 0 ? state.selection : undefined);
      this.#needsDrawing = true;
    }
    const { container } = this.viewport;
    container.update(now - this.#now);
    this.#now = now;
    const { zoom } = this.viewport;
    if (container.dirty) {
      container.dirty = false;
      this.#isMoved = true;
    }
    if (!this.#needsDrawing && !this.#isMoved) return;

    this.#scene.setPreview(this.#previews(state.preview));
    this.#scene.setEditing(state.editing);
    this.#scene.update(zoom);
    const { box } = this.viewport;
    this.#scene.cull(box, zoom, this.#app.renderer.resolution);
    this.#decorations.draw({
      state,
      lookup: this.#scene.node,
      peers: session.peers.getState(),
      canEdit: session.readOnly() === null,
      zoom,
      toScreen: (at) => this.viewport.toScreen(at),
    });
    this.#app.render();
    if (this.#isMoved) this.#tellMoved(state.pageId, box);
    this.#needsDrawing = false;
    this.#isMoved = false;
  };

  #tellMoved(pageId: string | null, box: Box) {
    const { zoom, center } = this.viewport;
    this.camera.setState({ x: box.x, y: box.y, zoom });
    this.#parts.session.presence.send({ viewport: pageId ? { pageId, ...center, zoom } : null });
  }

  /** Ours, and what others are dragging at the moment. */
  #previews(own: ReadonlyMap<string, NodeChanges>): ReadonlyMap<string, NodeChanges> {
    const dragging = this.#parts.session.peers.getState().filter((it) => it.drag);
    if (dragging.length === 0) return own;
    const { view } = this.#parts.session;
    const all = new Map<string, NodeChanges>();
    for (const { drag } of dragging) {
      for (const id of drag?.nodeIds ?? []) {
        const node = view.node(id);
        if (node && drag) all.set(id, moved(node, { x: drag.dx, y: drag.dy }, view.node));
      }
    }
    for (const [id, changes] of own) all.set(id, changes);
    return all;
  }

  #follow() {
    const { editor, session } = this.#parts;
    const { following } = editor.getState();
    if (following === null) return;
    const peer = session.peers.getState().find((it) => it.client === following);
    if (!peer) editor.setState({ following: null });
    else if (peer.viewport) {
      const { pageId, x, y, zoom } = peer.viewport;
      if (pageId !== editor.getState().pageId) {
        editor.setState({ pageId, selection: [], editing: null });
      }
      this.viewport.show({ x, y }, zoom);
    }
  }
}
