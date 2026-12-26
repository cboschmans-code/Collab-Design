import type { FONTS } from "@collab/canvas-model";

/** The fonts of the computer itself, so that a canvas opens without a download. */
export const FONT_FAMILIES: Record<string, string> = {
  Sans: "ui-sans-serif, system-ui, sans-serif",
  Serif: "ui-serif, Georgia, serif",
  Mono: "ui-monospace, Menlo, Consolas, monospace",
} satisfies Record<(typeof FONTS)[number], string>;

export const DEFAULT_INK = "#1e293b";
