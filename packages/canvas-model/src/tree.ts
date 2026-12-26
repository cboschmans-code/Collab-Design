/** What decides where a node is in the stack of layers. */
export interface Layer {
  id: string;
  parentId: string | null;
  z: string;
}

export interface Tree<T extends Layer> {
  /** What is directly in a frame, or on the page itself for null. From back to front. */
  children: ReadonlyMap<string | null, readonly T[]>;
  /** From back to front: a frame, then what is in it, then what is in front of the frame. */
  all: readonly T[];
  /** What each node is really in, which can differ from its own `parentId`. */
  parents: ReadonlyMap<string, string | null>;
}

/**
 * Puts the nodes of one page in order. People edit at the same moment, so a frame can be gone, or two
 * frames can be in each other. Everything ends up somewhere, and in the same place for everyone.
 */
export function buildTree<T extends Layer>(nodes: Iterable<T>): Tree<T> {
  const sorted = [...nodes].sort((a, b) => compare(a.z, b.z) || compare(a.id, b.id));
  const known = new Set(sorted.map((it) => it.id));
  const children = new Map<string | null, T[]>();
  const parents = new Map<string, string | null>();
  const put = (parentId: string | null, node: T) => {
    parents.set(node.id, parentId);
    const siblings = children.get(parentId);
    if (siblings) siblings.push(node);
    else children.set(parentId, [node]);
  };
  for (const node of sorted) {
    put(node.parentId !== null && known.has(node.parentId) ? node.parentId : null, node);
  }

  const seen = new Set<T>();
  const add = (first: T) => {
    // Not recursive: nesting has no limit.
    const stack = [first];
    for (let node = stack.pop(); node; node = stack.pop()) {
      if (seen.has(node)) continue;
      seen.add(node);
      stack.push(...(children.get(node.id) ?? []).toReversed());
    }
  };
  children.get(null)?.forEach(add);
  for (const node of sorted) {
    if (seen.has(node)) continue;
    // In a loop of frames without a top: let it out.
    children.set(
      node.parentId,
      (children.get(node.parentId) ?? []).filter((it) => it !== node),
    );
    put(null, node);
    add(node);
  }
  return { children, all: [...seen], parents };
}

/** Not localeCompare: fractional indexes sort by character code. */
const compare = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);
