import { Navigate } from "react-router";
import { useCurrentWorkspace } from "@/features/workspaces";
import { remembered } from "@/shared/lib";
import { Notice } from "@/shared/ui";
import { useChannels } from "./queries";

/** The last open channel of a workspace, or else the first. */
export function ChannelHome() {
  const workspace = useCurrentWorkspace();
  return workspace ? <Redirect id={workspace.id} slug={workspace.slug} /> : null;
}

function Redirect({ id, slug }: { id: string; slug: string }) {
  const { data: channels } = useChannels(id);
  if (!channels) return null;
  const usable = channels.filter((it) => !it.archived);
  const last = remembered(`channel.${id}`);
  const target = usable.find((it) => it.id === last) ?? usable[0];
  if (target) return <Navigate to={`/w/${slug}/c/${target.id}`} replace />;
  return (
    <Notice title="No conversations yet">
      <p className="text-slate-600">
        Create or join a channel, or send someone a direct message, from the list on the left.
      </p>
    </Notice>
  );
}
