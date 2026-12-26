/** People that were mentioned in a text field, by the name that stands there after the @. */
export type Mentions = ReadonlyMap<string, string>;

const MENTION = /<@([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})>/g;

/** What the server gets: `@Ada Lovelace` becomes `<@id>`. */
export function encodeMentions(text: string, mentions: Mentions): string {
  if (mentions.size === 0) return text;
  // The longest name first, or "@Ada" would match in "@Ada Lovelace".
  const names = [...mentions.keys()].sort((a, b) => b.length - a.length).map(escape);
  const pattern = new RegExp(`@(${names.join("|")})(?![\\p{L}\\p{N}])`, "gu");
  return text.replace(pattern, (whole, name: string) => {
    const id = mentions.get(name);
    return id ? `<@${id}>` : whole;
  });
}

/** What the user sees while editing. The names must be loaded already. */
export function decodeMentions(
  text: string,
  nameOf: (id: string) => string | undefined,
): { text: string; mentions: Mentions } {
  const mentions = new Map<string, string>();
  const decoded = text.replace(MENTION, (whole, id: string) => {
    const name = nameOf(id);
    if (!name) return whole;
    const label = mentionLabel({ id, displayName: name, email: id }, mentions);
    mentions.set(label, id);
    return `@${label}`;
  });
  return { text: decoded, mentions };
}

/** The name to insert. Someone with the same name as an earlier mention gets their email with it. */
export function mentionLabel(
  user: { id: string; displayName: string; email: string },
  mentions: Mentions,
): string {
  const other = mentions.get(user.displayName);
  return other && other !== user.id ? `${user.displayName} (${user.email})` : user.displayName;
}

/** The word that the user is typing after an @, just before the cursor. */
export function mentionQuery(
  text: string,
  cursor: number,
): { start: number; query: string } | null {
  const match = /(?:^|[\s(])@([^\s@][^@\n]{0,40})?$/.exec(text.slice(0, cursor));
  if (!match) return null;
  const query = match[1] ?? "";
  return { start: cursor - query.length - 1, query };
}

function escape(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}
