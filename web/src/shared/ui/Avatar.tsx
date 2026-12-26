const COLOURS = [
  "bg-rose-600",
  "bg-orange-700",
  "bg-emerald-700",
  "bg-teal-700",
  "bg-sky-700",
  "bg-indigo-600",
  "bg-purple-600",
  "bg-pink-700",
];

/** Initials, in a colour that stays the same for a person. */
export function Avatar({ id, name, size = 36 }: { id: string; name: string; size?: number }) {
  const initials = name
    .split(/\s+/)
    .filter(Boolean)
    .map((it) => Array.from(it)[0])
    .filter((_, index, all) => index === 0 || index === all.length - 1)
    .join("")
    .toUpperCase();
  const colour = COLOURS[parseInt(id.slice(-4), 16) % COLOURS.length] ?? COLOURS[0];
  return (
    <span
      aria-hidden
      className={`inline-flex shrink-0 items-center justify-center rounded-md font-semibold text-white ${colour}`}
      style={{ width: size, height: size, fontSize: size * 0.4 }}
    >
      {initials}
    </span>
  );
}
