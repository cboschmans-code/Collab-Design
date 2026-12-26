const PREFIX = "canvas:";

/**
 * The browser keeps a copy of a canvas, with the edits that did not reach the server yet. One per user:
 * what someone else left on this computer must not end up in a canvas under another name.
 */
export const canvasCopyName = (userId: string, documentId: string) =>
  `${PREFIX}${userId}:${documentId}`;

export function deleteCanvasCopy(name: string): Promise<void> {
  return new Promise((resolve) => {
    const request = indexedDB.deleteDatabase(name);
    request.onsuccess = request.onerror = request.onblocked = () => resolve();
  });
}

/** When someone signs out: nobody else who uses this browser may find them. */
export async function clearCanvasCopies(): Promise<void> {
  const all = await indexedDB.databases();
  const names = all.flatMap(({ name }) => (name?.startsWith(PREFIX) ? [name] : []));
  await Promise.all(names.map(deleteCanvasCopy));
}
