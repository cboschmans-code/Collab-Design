import type { Message } from "@collab/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { useCurrentWorkspace } from "@/features/workspaces";
import { Button } from "@/shared/ui";
import { knownUserName } from "@/shared/users";
import { decodeMentions, encodeMentions } from "../model/mentions";
import { useEditMessage } from "../queries";
import { MentionField } from "./MentionField";

export function MessageEditor({ message, onClose }: { message: Message; onClose: () => void }) {
  const queryClient = useQueryClient();
  const workspace = useCurrentWorkspace();
  const edit = useEditMessage();
  const field = useRef<HTMLTextAreaElement>(null);
  const [value, setValue] = useState(() =>
    decodeMentions(message.text, (id) => knownUserName(queryClient, id)),
  );

  // A message may be just files.
  const complete = !!value.text.trim() || message.assetIds.length > 0;

  function save() {
    const text = encodeMentions(value.text, value.mentions);
    if (!complete) return;
    if (text !== message.text) edit.mutate({ message, text });
    onClose();
  }

  return (
    <div className="my-1 rounded-lg border border-slate-300 bg-white focus-within:border-accent">
      <MentionField
        ref={field}
        value={value}
        onChange={setValue}
        onSubmit={save}
        onCancel={onClose}
        label="Edit message"
        workspaceId={workspace?.id ?? ""}
        autoFocus
      />
      <div className="flex justify-end gap-2 p-1.5">
        <Button onClick={onClose}>Cancel</Button>
        <Button look="primary" disabled={!complete} onClick={save}>
          Save
        </Button>
      </div>
    </div>
  );
}
