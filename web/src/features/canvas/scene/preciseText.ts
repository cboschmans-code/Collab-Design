import { CanvasPool, CanvasTextMetrics } from "pixi.js";

/** For fields on top of the canvas, which have to break lines at the same place. */
export const PRECISE = "geometricPrecision";

let isPrecise = false;

/**
 * Has Pixi measure and draw letters at their exact width. Some browsers, such as the one that makes
 * the exports, round it to whole pixels otherwise, and then lines break elsewhere. Pixi has no
 * setting for this. Safari does not know the property, and ignores it.
 */
export function makeTextPrecise() {
  if (isPrecise) return;
  isPrecise = true;
  CanvasTextMetrics._context.textRendering = PRECISE;
  const take = CanvasPool.getOptimalCanvasAndContext.bind(CanvasPool);
  CanvasPool.getOptimalCanvasAndContext = (...size) => {
    const taken = take(...size);
    taken.context.textRendering = PRECISE;
    return taken;
  };
}
