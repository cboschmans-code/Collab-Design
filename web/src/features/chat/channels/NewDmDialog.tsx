import type { User, Workspace } from "@collab/api-client";
import { useState } from "react";
import { useNavigate } from "react-router";
import { PeoplePicker } from "@/features/workspaces";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { Button, Modal } from "@/shared/ui";
import { useOpenDm } from "../queries";

export function NewDmDialog({ workspace, onClose }: { workspace: Workspace; onClose: () => void }) {
  const openDm = useOpenDm(workspace.id);
  const navigate = useNavigate();
  const me = useMe();
  const [people, setPeople] = useState<User[]>([]);
  return (
    <Modal title="New direct message" onClose={onClose}>
      <PeoplePicker
        workspaceId={workspace.id}
        chosen={people}
        onChange={setPeople}
        exclude={[me.id]}
        max={8}
      />
      {openDm.isError && <p className="text-sm text-red-700">{errorText(openDm.error)}</p>}
      <Button
        look="primary"
        className="self-end"
        disabled={people.length === 0 || openDm.isPending}
        onClick={() =>
          openDm.mutate(people, {
            onSuccess: (channel) => {
              onClose();
              void navigate(`/w/${workspace.slug}/c/${channel.id}`);
            },
          })
        }
      >
        Open
      </Button>
    </Modal>
  );
}
