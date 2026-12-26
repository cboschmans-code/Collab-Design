import type { Workspace } from "@collab/api-client";
import { useState } from "react";
import { errorText } from "@/shared/api";
import { Button, Modal } from "@/shared/ui";
import { useCanvasSettings, useSetCanvasSettings } from "./queries";

/** Whether people work on a canvas together, or one at a time. */
export function CanvasTab({ workspace }: { workspace: Workspace }) {
  const { data, isError } = useCanvasSettings(workspace.id);
  const change = useSetCanvasSettings(workspace.id);
  const [asking, setAsking] = useState(false);
  if (isError) return <p className="text-sm text-red-700">The settings did not load.</p>;
  if (!data) return null;
  const { collaborationEnabled: isOn } = data;
  return (
    <div className="flex max-w-md flex-col gap-4">
      <p role="status" className="font-medium">
        {isOn ? "People can work on a canvas together." : "People work on a canvas one at a time."}
      </p>
      <p className="text-sm text-slate-600">
        Together, everyone sees the changes and the cursors of the others at once. One at a time,
        changes are saved every few seconds, and others see them when they open the canvas.
      </p>
      <Button
        look={isOn ? "plain" : "primary"}
        className="self-start"
        onClick={() => setAsking(true)}
      >
        {isOn ? "Turn working together off" : "Turn working together on"}
      </Button>
      {asking && (
        <Modal
          title={isOn ? "Turn working together off?" : "Turn working together on?"}
          onClose={() => setAsking(false)}
        >
          <p>Canvases that are open now reload for everyone. No work is lost.</p>
          {change.isError && (
            <p role="alert" className="text-sm text-red-700">
              {errorText(change.error)}
            </p>
          )}
          <Button
            look="primary"
            className="self-end"
            disabled={change.isPending}
            onClick={() =>
              change.mutate({ collaborationEnabled: !isOn }, { onSuccess: () => setAsking(false) })
            }
          >
            {isOn ? "Turn off" : "Turn on"}
          </Button>
        </Modal>
      )}
    </div>
  );
}
