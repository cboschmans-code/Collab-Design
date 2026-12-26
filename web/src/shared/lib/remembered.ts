/** Small conveniences that survive a visit, such as the last open channel. Nothing private. */
export function remember(name: string, value: string) {
  try {
    localStorage.setItem(`collab.${name}`, value);
  } catch {
    // Storage is full or blocked. We can do without.
  }
}

export function remembered(name: string): string | null {
  try {
    return localStorage.getItem(`collab.${name}`);
  } catch {
    return null;
  }
}
