import {
  buildTree,
  canvasRoots,
  getterOf,
  type PlainNode,
  type PlainPage,
  readNode,
  readPages,
  type Tree,
} from "@collab/canvas-model";
import type * as Y from "yjs";

const EMPTY: Tree<PlainNode> = buildTree([]);

/**
 * What is in the document, in a form that is quick to draw and to search. It only follows the
 * document: changes go into the `Y.Doc`, and come back here, whoever made them.
 */
export class DocumentView {
  readonly #doc: Y.Doc;
  /** As written, and with the frame that everyone sees each node in. */
  readonly #raw = new Map<string, PlainNode>();
  readonly #nodes = new Map<string, PlainNode>();
  readonly #trees = new Map<string, Tree<PlainNode>>();
  readonly #listeners = new Set<(changed: ReadonlySet<string>) => void>();
  #pages: PlainPage[];
  #version = 0;

  constructor(doc: Y.Doc) {
    this.#doc = doc;
    const { nodes, pages, pageOrder } = canvasRoots(doc);
    this.#pages = readPages(doc);
    this.#read(nodes.keys());
    nodes.observeDeep(this.#onNodes);
    pages.observeDeep(this.#onPages);
    pageOrder.observe(this.#onPages);
  }

  readonly node = (id: string): PlainNode | undefined => this.#nodes.get(id);

  get pages(): readonly PlainPage[] {
    return this.#pages;
  }

  /** Goes up with each change. */
  readonly version = () => this.#version;

  tree(pageId: string): Tree<PlainNode> {
    return this.#trees.get(pageId) ?? EMPTY;
  }

  /** Tells which nodes are new, different or gone. None when it is about the pages. */
  readonly subscribe = (listener: (changed: ReadonlySet<string>) => void) => {
    this.#listeners.add(listener);
    return () => void this.#listeners.delete(listener);
  };

  destroy() {
    const { nodes, pages, pageOrder } = canvasRoots(this.#doc);
    nodes.unobserveDeep(this.#onNodes);
    pages.unobserveDeep(this.#onPages);
    pageOrder.unobserve(this.#onPages);
    this.#listeners.clear();
  }

  readonly #onNodes = (events: Y.YEvent<Y.AbstractType<unknown>>[]) => {
    const changed = new Set<string>();
    for (const { path, changes } of events) {
      if (path.length > 0) changed.add(String(path[0]));
      else for (const id of changes.keys.keys()) changed.add(id);
    }
    this.#changed(this.#read(changed));
  };

  readonly #onPages = () => {
    this.#pages = readPages(this.#doc);
    this.#changed(new Set());
  };

  #changed(ids: ReadonlySet<string>) {
    this.#version++;
    for (const it of this.#listeners) it(ids);
  }

  #read(ids: Iterable<string>): Set<string> {
    const { nodes } = canvasRoots(this.#doc);
    const changed = new Set<string>();
    const pages = new Set<string>();
    for (const id of ids) {
      changed.add(id);
      const get = getterOf(nodes.get(id));
      const node = get && readNode(id, get);
      const before = this.#raw.get(id);
      if (before) pages.add(before.pageId);
      if (node) {
        this.#raw.set(id, node);
        pages.add(node.pageId);
      } else {
        this.#raw.delete(id);
        this.#nodes.delete(id);
      }
    }
    for (const pageId of pages) this.#order(pageId, changed);
    return changed;
  }

  #order(pageId: string, changed: Set<string>) {
    const onPage = [...this.#raw.values()].filter((it) => it.pageId === pageId);
    const { parents } = buildTree(onPage);
    const placed = onPage.map((it) => {
      const parentId = parents.get(it.id) ?? null;
      const before = this.#nodes.get(it.id);
      if (before && before.parentId !== parentId) changed.add(it.id);
      if (before && !changed.has(it.id)) return before;
      const node = { ...it, parentId };
      this.#nodes.set(it.id, node);
      return node;
    });
    this.#trees.set(pageId, buildTree(placed));
  }
}
