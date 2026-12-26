import {
  type Anchor,
  ANCHOR_PLACES,
  type Box,
  connectorPath,
  cornersOf,
  type Lookup,
  pageMatrix,
  type PlainNode,
  type Point,
} from "@collab/canvas-model";
import { Graphics } from "pixi.js";
import type { EditorState } from "../editorState";
import { handlePoint, selectionFrame } from "../interaction/handles";
import { anchorPoint, isFree } from "../interaction/hitTest";
import type { Peer } from "../session/presence";

const ACCENT = "#4f46e5";
const GUIDE = "#e11d48";
const HANDLE_PX = 8;

export interface Drawing {
  state: EditorState;
  lookup: Lookup;
  peers: readonly Peer[];
  canEdit: boolean;
  zoom: number;
  toScreen: (at: Point) => Point;
}

/** The lines on top of the page: what is selected, by whom, and what is being drawn. In pixels. */
export class Decorations {
  readonly graphics = new Graphics();

  draw({ state, lookup, peers, canEdit, zoom, toScreen }: Drawing) {
    const { graphics } = this;
    const { pageId, selection, outline, line, target, guides, tool, editing } = state;
    graphics.clear();
    const shape = (points: readonly Point[], close = true) =>
      graphics.poly(
        points.map((it) => toScreen(it)),
        close,
      );
    const around = (node: PlainNode) => {
      if (node.type === "connector") shape(connectorPath(node, lookup) ?? [], false);
      else shape(cornersOf(pageMatrix(node, lookup), node));
    };
    const existing = (ids: readonly string[]) =>
      ids.map(lookup).filter((it) => it?.pageId === pageId) as PlainNode[];

    for (const peer of peers) {
      for (const node of existing(peer.selection)) {
        around(node);
        graphics.stroke({ color: peer.colour, width: 1.5 });
      }
    }

    const selected = existing(selection);
    for (const node of selected) {
      around(node);
      graphics.stroke({ color: ACCENT, width: 1.5 });
    }
    const frame = selectionFrame(selected, lookup);
    if (frame && selected.length > 1) {
      shape(cornersOf(frame.matrix, frame));
      graphics.stroke({ color: ACCENT, width: 1 });
    }
    const [single] = selected;
    if (canEdit && tool === "select" && !editing && single && selected.length === 1) {
      const handles =
        single.type === "connector"
          ? endsOf(connectorPath(single, lookup))
          : (frame?.handles ?? []).map((it) => frame && handlePoint(frame, it, zoom));
      if (isFree(single, lookup)) {
        for (const it of handles) if (it) this.#handle(toScreen(it));
      }
    }

    const node = target === null ? undefined : lookup(target);
    if (node) {
      around(node);
      graphics.stroke({ color: ACCENT, width: 2 });
      if (tool === "connector" || single?.type === "connector") {
        for (const it of Object.keys(ANCHOR_PLACES) as Anchor[]) {
          this.#handle(toScreen(anchorPoint(node, it, lookup)));
        }
      }
    }
    if (line) {
      shape(line, false);
      graphics.stroke({ color: ACCENT, width: 2 });
    }
    if (outline) this.#outline(outline.kind, outline.box, toScreen, zoom);
    for (const { axis, at, from, to } of guides) {
      const ends =
        axis === "x"
          ? [from, to].map((y) => ({ x: at, y }))
          : [from, to].map((x) => ({ x, y: at }));
      shape(ends, false);
      graphics.stroke({ color: GUIDE, width: 1 });
    }
  }

  #handle({ x, y }: Point) {
    this.graphics
      .rect(x - HANDLE_PX / 2, y - HANDLE_PX / 2, HANDLE_PX, HANDLE_PX)
      .fill("#ffffff")
      .stroke({ color: ACCENT, width: 1.5 });
  }

  #outline(kind: string, box: Box, toScreen: Drawing["toScreen"], zoom: number) {
    const { x, y } = toScreen(box);
    const [width, height] = [box.width * zoom, box.height * zoom];
    if (kind === "ellipse") {
      this.graphics.ellipse(x + width / 2, y + height / 2, width / 2, height / 2);
    } else this.graphics.rect(x, y, width, height);
    if (kind === "marquee") this.graphics.fill({ color: ACCENT, alpha: 0.08 });
    this.graphics.stroke({ color: ACCENT, width: 1 });
  }
}

const endsOf = (path: readonly Point[] | null) => [path?.[0], path?.at(-1)];
