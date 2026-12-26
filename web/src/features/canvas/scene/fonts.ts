import type { FONTS, PlainNode } from "@collab/canvas-model";
import "@fontsource-variable/noto-sans/wght.css";
import "@fontsource-variable/noto-sans-mono/wght.css";
import "@fontsource-variable/noto-serif/wght.css";

/**
 * Fonts of our own, so that lines break at the same place for everyone and in exports. They are in
 * parts by script, and the browser only loads the parts that a text needs. Scripts that they do not
 * have, such as Chinese, come from the fonts of the computer.
 */
const FONT_FAMILIES: Record<string, string> = {
  Sans: '"Noto Sans Variable", system-ui, sans-serif',
  Serif: '"Noto Serif Variable", Georgia, serif',
  Mono: '"Noto Sans Mono Variable", Menlo, Consolas, monospace',
} satisfies Record<(typeof FONTS)[number], string>;

export const DEFAULT_INK = "#1e293b";

export type TextNode = Extract<PlainNode, { type: "text" }>;

export const familyOf = (node: TextNode) => FONT_FAMILIES[node.fontFamily] ?? "sans-serif";
export const weightOf = (node: TextNode) => String(Math.round(node.fontWeight / 100) * 100);

/** Pixi measures a font with these, whatever the text is, and remembers the outcome. */
const MEASURED = "|ÉqÅM";

const fontOf = (node: TextNode) => `${weightOf(node)} 16px ${familyOf(node)}`;
const lettersOf = (node: TextNode) => MEASURED + node.text;

export interface TextFonts {
  /** Whether a text can be drawn. If not, it can be later. */
  isReady(node: TextNode): boolean;
}

/**
 * Has the browser load the fonts of texts. Drawing on a canvas does not wait for that: a text would
 * come out in another font, and Pixi would keep that picture and its size.
 */
export class Fonts implements TextFonts {
  onLoaded: (nodeId: string) => void = () => undefined;
  /** Without a connection, for example. These texts are drawn in a font of the computer. */
  readonly #failed = new Set<string>();

  isReady(node: TextNode): boolean {
    const font = fontOf(node);
    if (this.#failed.has(font) || document.fonts.check(font, lettersOf(node))) return true;
    document.fonts
      .load(font, lettersOf(node))
      .catch(() => this.#failed.add(font))
      .finally(() => this.onLoaded(node.id));
    return false;
  }
}

/** Rejects when a font cannot be loaded. */
export async function loadFonts(nodes: readonly PlainNode[]): Promise<void> {
  const letters = new Map<string, Set<string>>();
  for (const node of nodes) {
    if (node.type !== "text") continue;
    const known = letters.get(fontOf(node)) ?? new Set();
    for (const it of lettersOf(node)) known.add(it);
    letters.set(fontOf(node), known);
  }
  await Promise.all([...letters].map(([font, it]) => document.fonts.load(font, [...it].join(""))));
}
