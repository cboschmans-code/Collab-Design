import { ContextMenu } from "radix-ui";
import type { ReactNode } from "react";
import { useCanEdit, useEditor, useSelected } from "../context";

/** The menu under the right mouse button. */
export function NodeMenu({ children }: { children: ReactNode }) {
  const { commands } = useEditor();
  const selected = useSelected();
  const canEdit = useCanEdit();
  const isLocked = selected.every((it) => it.locked);
  const ids = selected.map((it) => it.id);
  return (
    <ContextMenu.Root modal={false}>
      <ContextMenu.Trigger asChild>{children}</ContextMenu.Trigger>
      <ContextMenu.Portal>
        <ContextMenu.Content className="z-30 min-w-48 rounded-md border border-slate-200 bg-white p-1 text-sm shadow-lg">
          {canEdit && selected.length > 0 ? (
            <>
              <Item onSelect={() => commands.duplicate()} keys="Ctrl+D">
                Duplicate
              </Item>
              <Item onSelect={() => commands.arrange("front")} keys="]">
                Bring to front
              </Item>
              <Item onSelect={() => commands.arrange("back")} keys="[">
                Send to back
              </Item>
              <Item onSelect={() => commands.update(ids, { locked: !isLocked })}>
                {isLocked ? "Unlock" : "Lock"}
              </Item>
              <Item onSelect={() => commands.remove()} keys="Delete">
                Delete
              </Item>
            </>
          ) : (
            <Item onSelect={() => commands.selectAll()} keys="Ctrl+A">
              Select all
            </Item>
          )}
        </ContextMenu.Content>
      </ContextMenu.Portal>
    </ContextMenu.Root>
  );
}

function Item({
  onSelect,
  keys,
  children,
}: {
  onSelect: () => void;
  keys?: string;
  children: ReactNode;
}) {
  return (
    <ContextMenu.Item
      onSelect={onSelect}
      className="flex justify-between gap-6 rounded px-3 py-1.5 outline-none data-highlighted:bg-slate-100"
    >
      {children}
      {keys && <span className="text-slate-500">{keys}</span>}
    </ContextMenu.Item>
  );
}
