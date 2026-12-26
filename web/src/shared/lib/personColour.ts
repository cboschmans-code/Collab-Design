/** All dark enough for white text. */
const COLOURS = [
  "#e11d48",
  "#c2410c",
  "#047857",
  "#0f766e",
  "#0369a1",
  "#4f46e5",
  "#9333ea",
  "#be185d",
] as const;

/** Stays the same for a person, everywhere. */
export const personColour = (id: string): string =>
  COLOURS[parseInt(id.slice(-4), 16) % COLOURS.length] ?? COLOURS[0];
