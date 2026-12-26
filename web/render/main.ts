import * as Y from "yjs";
import { DocumentView } from "@/features/canvas/session/DocumentView";
import { drawPage } from "./drawPage";
import type { RenderJob, RenderResult } from "./job";
import { PictureUnavailable } from "./Pictures";
import { paperOf } from "./plan";

/** For canvas-render, which opens this page for one picture and then closes it. */
globalThis.renderCanvas = async (job: RenderJob): Promise<RenderResult> => {
  const doc = new Y.Doc();
  const state = await fetch("/snapshot");
  try {
    Y.applyUpdate(doc, new Uint8Array(await state.arrayBuffer()));
  } catch {
    return { failure: "UNREADABLE_SNAPSHOT" };
  }
  const view = new DocumentView(doc);
  const page =
    job.pageId === undefined ? view.pages[0] : view.pages.find((it) => it.id === job.pageId);
  if (!page) return { failure: "PAGE_NOT_FOUND" };
  try {
    const { canvas, plan } = await drawPage(view, page, job);
    const png = await pngOf(canvas);
    if (job.format === "png") return { png: await base64Of(png) };
    await show(png);
    return { paper: paperOf(plan) };
  } catch (error) {
    if (error instanceof PictureUnavailable) return { failure: "PICTURE_UNAVAILABLE" };
    throw error;
  }
};

const pngOf = (canvas: HTMLCanvasElement) =>
  new Promise<Blob>((resolve, reject) => {
    canvas.toBlob((it) => (it ? resolve(it) : reject(new Error("No picture"))), "image/png");
  });

async function base64Of(blob: Blob): Promise<string> {
  const reader = new FileReader();
  const read = new Promise((resolve, reject) => {
    reader.onload = resolve;
    reader.onerror = () => reject(reader.error ?? new Error("No picture"));
  });
  reader.readAsDataURL(blob);
  await read;
  return String(reader.result).split(",", 2)[1] ?? "";
}

async function show(png: Blob) {
  const image = new Image();
  image.src = URL.createObjectURL(png);
  await image.decode();
  document.body.append(image);
}
