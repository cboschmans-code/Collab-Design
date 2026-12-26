import { addPage, deletePage, updatePage } from "@collab/canvas-model";
import { Plus, Trash2 } from "lucide-react";
import { IconButton } from "@/shared/ui";
import { useCanEdit, useEditor, useEditorState, useView } from "../context";
import { openPage } from "../editorState";
import { EditableName, Panel } from "./Panel";

export function PagesPanel() {
  const { session, editor } = useEditor();
  const { view } = useView();
  const pageId = useEditorState((it) => it.pageId);
  const canEdit = useCanEdit();
  const add = () => {
    const id = session.edit((doc) => addPage(doc, `Page ${view.pages.length + 1}`));
    if (id) openPage(editor, id);
  };
  return (
    <Panel
      title="Pages"
      className="max-h-48 border-b border-slate-200"
      action={
        canEdit && (
          <IconButton label="Add a page" onClick={add}>
            <Plus size={14} />
          </IconButton>
        )
      }
    >
      <ul className="overflow-y-auto px-1 pb-2">
        {view.pages.map(({ id, name }) => (
          <li
            key={id}
            className={`group flex items-center rounded text-sm ${id === pageId ? "bg-accent-soft font-medium" : "hover:bg-slate-100"}`}
          >
            <button
              type="button"
              aria-current={id === pageId ? "page" : undefined}
              onClick={() => openPage(editor, id)}
              className="flex min-w-0 flex-1 px-2 py-1 text-left"
            >
              <EditableName
                name={name}
                label="Name of the page"
                canEdit={canEdit}
                onRename={(to) => session.edit((doc) => updatePage(doc, id, { name: to }))}
              />
            </button>
            {canEdit && view.pages.length > 1 && (
              <IconButton
                label={`Delete ${name}`}
                className="opacity-0 group-hover:opacity-100 focus-visible:opacity-100"
                onClick={() => session.edit((doc) => deletePage(doc, id))}
              >
                <Trash2 size={14} />
              </IconButton>
            )}
          </li>
        ))}
      </ul>
    </Panel>
  );
}
