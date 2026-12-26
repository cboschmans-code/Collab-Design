import type { Box, Point } from "@collab/canvas-model";
import { Viewport as PixiViewport } from "pixi-viewport";
import type { EventSystem } from "pixi.js";

export const MIN_ZOOM = 0.1;
export const MAX_ZOOM = 32;
const MARGIN_PX = 60;

/** Which part of the page is on the screen. */
export class Viewport {
  readonly container: PixiViewport;
  #isPanning = false;

  constructor(events: EventSystem) {
    this.container = new PixiViewport({ events, noTicker: true, passiveWheel: false });
    this.container
      .clampZoom({ minScale: MIN_ZOOM, maxScale: MAX_ZOOM })
      .pinch()
      // The wheel moves the page, like everywhere else; with Control, or a pinch, it zooms.
      .wheel({ trackpadPinch: true, wheelZoom: false });
    this.#drag();
  }

  /** Whether the pointer moves the page itself. The middle button always does. */
  set isPanning(value: boolean) {
    if (value === this.#isPanning) return;
    this.#isPanning = value;
    this.#drag();
  }

  #drag() {
    this.container.drag({
      wheel: true,
      mouseButtons: this.#isPanning ? "all" : "middle",
      disableOneFingerDrag: !this.#isPanning,
    });
  }

  /** Says when the person moves the page, not when the code does. */
  onMoved(listener: () => void) {
    this.container.on("moved", listener);
    this.container.on("zoomed", listener);
  }

  get zoom(): number {
    return this.container.scale.x;
  }

  get center(): Point {
    const { x, y } = this.container.center;
    return { x, y };
  }

  toPage(at: Point): Point {
    const { x, y } = this.container.toWorld(at.x, at.y);
    return { x, y };
  }

  toScreen(at: Point): Point {
    const { x, y } = this.container.toScreen(at.x, at.y);
    return { x, y };
  }

  /** The part of the page that is visible. */
  get box(): Box {
    const { x, y } = this.toPage({ x: 0, y: 0 });
    const { screenWidth, screenHeight } = this.container;
    return { x, y, width: screenWidth / this.zoom, height: screenHeight / this.zoom };
  }

  show(center: Point, zoom = this.zoom) {
    this.container.setZoom(Math.min(Math.max(zoom, MIN_ZOOM), MAX_ZOOM));
    this.container.moveCenter(center.x, center.y);
  }

  /** Makes a part of the page fit, without enlarging it. */
  fit(box: Box, maxZoom = 1) {
    const { screenWidth, screenHeight } = this.container;
    const zoom = Math.min(
      (screenWidth - 2 * MARGIN_PX) / Math.max(box.width, 1),
      (screenHeight - 2 * MARGIN_PX) / Math.max(box.height, 1),
      maxZoom,
    );
    this.show({ x: box.x + box.width / 2, y: box.y + box.height / 2 }, zoom);
  }

  resize(width: number, height: number) {
    const { center } = this;
    this.container.resize(width, height);
    this.container.moveCenter(center.x, center.y);
  }
}
