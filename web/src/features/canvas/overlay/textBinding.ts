import { setText, textChange, textOf } from "@collab/canvas-model";
import type * as Y from "yjs";

/**
 * Ties a text field to a text in the document. What others type appears without moving the caret away
 * from its place. While someone composes a character (Japanese, accents), the field is left alone.
 */
export function bindText(
  field: HTMLTextAreaElement,
  doc: Y.Doc,
  id: string,
  type: (change: (doc: Y.Doc) => void) => void,
): () => void {
  const text = textOf(doc, id);
  if (!text) return () => undefined;
  /** What the field and the document agreed on last. */
  let agreed = text.toJSON();
  let isComposing = false;
  field.value = agreed;

  const push = () => {
    const mine = textChange(agreed, field.value);
    const now = text.toJSON();
    if (now !== agreed) {
      // Others typed in the meantime: do the same change on theirs, instead of undoing it.
      const theirs = textChange(agreed, now);
      if (theirs.start < mine.start) mine.start += theirs.added.length - theirs.removed;
      const start = Math.min(Math.max(mine.start, 0), now.length);
      field.value = now.slice(0, start) + mine.added + now.slice(start + mine.removed);
      field.setSelectionRange(start + mine.added.length, start + mine.added.length);
    }
    agreed = field.value;
    type((it) => setText(it, id, agreed));
  };
  const pull = () => {
    const now = text.toJSON();
    if (isComposing || now === field.value) {
      if (!isComposing) agreed = now;
      return;
    }
    const { start, removed, added } = textChange(field.value, now);
    const shift = (at: number) =>
      at <= start ? at : Math.max(at + added.length - removed, start + added.length);
    const [from, to] = [shift(field.selectionStart), shift(field.selectionEnd)];
    field.value = agreed = now;
    field.setSelectionRange(from, to);
  };
  const onInput = () => {
    if (!isComposing) push();
  };
  const onStart = () => {
    isComposing = true;
  };
  const onEnd = () => {
    isComposing = false;
    push();
  };
  field.addEventListener("input", onInput);
  field.addEventListener("compositionstart", onStart);
  field.addEventListener("compositionend", onEnd);
  text.observe(pull);
  return () => {
    text.unobserve(pull);
    field.removeEventListener("input", onInput);
    field.removeEventListener("compositionstart", onStart);
    field.removeEventListener("compositionend", onEnd);
  };
}
