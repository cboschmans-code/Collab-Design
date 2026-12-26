import type { Box, PlainPage } from "@collab/canvas-model";
// The Content Security Policy forbids `eval`, which Pixi otherwise uses to set up its shaders.
import "pixi.js/unsafe-eval";
import { Application } from "pixi.js";
import { isShown } from "@/features/canvas/interaction/hitTest";
import { loadFonts } from "@/features/canvas/scene/fonts";
import { SceneGraph } from "@/features/canvas/scene/SceneGraph";
import type { DocumentView } from "@/features/canvas/session/DocumentView";
import type { RenderJob } from "./job";
import { Pictures } from "./Pictures";
import { type Plan, planOf } from "./plan";

/** The WebGL canvas draws one square at a time, so that its size does not limit the picture. */
const TILE = 2_048;

/** Draws a page as the editor does, on a canvas that is as large as the picture has to be. */
export async function drawPage(
  view: DocumentView,
  page: PlainPage,
  job: RenderJob,
): Promise<{ canvas: HTMLCanvasElement; plan: Plan }> {
  const app = new Application();
  await app.init({
    autoStart: false,
    preference: "webgl",
    antialias: true,
    resolution: 1,
    backgroundAlpha: 0,
    width: TILE,
    height: TILE,
  });
  let wasLost = false;
  app.canvas.addEventListener("webglcontextlost", () => (wasLost = true));
  const pictures = new Pictures();
  const scene = new SceneGraph(view, pictures, { isReady: () => true });
  await loadFonts(view.tree(page.id).all);
  app.stage.addChild(scene.root);
  scene.showPage(page.id);
  scene.update(1);

  const plan = planOf(drawnBox(scene), job);
  const { width, height, zoom, x, y } = plan;
  const shown = view.tree(page.id).all.filter((it) => isShown(it, view.node));
  for (const it of await pictures.load(shown, zoom)) scene.invalidateAsset(it);
  scene.update(zoom);

  const canvas = document.createElement("canvas");
  Object.assign(canvas, { width, height });
  const pen = canvas.getContext("2d");
  if (!pen) throw new Error("No canvas of this size");
  pen.fillStyle = page.background;
  pen.fillRect(0, 0, width, height);
  scene.root.scale.set(zoom);
  for (let top = 0; top < height; top += TILE) {
    for (let left = 0; left < width; left += TILE) {
      scene.root.position.set(-x * zoom - left, -y * zoom - top);
      const side = TILE / zoom;
      scene.cull({ x: x + left / zoom, y: y + top / zoom, width: side, height: side }, zoom, 1);
      app.render();
      pen.drawImage(app.canvas, left, top);
    }
  }
  if (wasLost || !canStillDraw(app.canvas)) throw new Error("The graphics process stopped");
  return { canvas, plan };
}

/**
 * When the browser runs out of memory, its graphics process is killed. Drawing then goes on without
 * an error, but nothing appears. So this draws something and looks whether it is there. The event
 * that tells it comes too late, because the squares are drawn without a pause.
 */
function canStillDraw(canvas: HTMLCanvasElement): boolean {
  const gl = canvas.getContext("webgl2") ?? canvas.getContext("webgl");
  if (!gl || gl.isContextLost()) return false;
  const pixel = new Uint8Array(4);
  gl.bindFramebuffer(gl.FRAMEBUFFER, null);
  gl.disable(gl.SCISSOR_TEST);
  gl.colorMask(true, true, true, true);
  gl.clearColor(1, 0, 1, 1);
  gl.clear(gl.COLOR_BUFFER_BIT);
  gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixel);
  return pixel.join() === "255,0,255,255";
}

/** With the lines around shapes, and without what is hidden or cut off by a frame. */
function drawnBox(scene: SceneGraph): Box | null {
  const { x, y, width, height } = scene.root.getLocalBounds();
  return width > 0 || height > 0 ? { x, y, width, height } : null;
}
