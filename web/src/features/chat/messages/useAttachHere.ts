import type { Channel } from "@collab/api-client";
import { useAttach } from "@/features/assets";

/** Files for the message that is being written in a channel or thread. */
export function useAttachHere(channel: Channel, threadRootId?: string) {
  return useAttach(threadRootId ?? channel.id, {
    workspaceId: channel.workspaceId,
    ownerType: "CHANNEL",
    ownerId: channel.id,
  });
}
