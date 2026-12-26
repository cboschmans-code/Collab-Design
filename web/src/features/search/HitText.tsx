import type { SearchHit } from "@collab/api-client";
import { FileText, MessageSquareText, Shapes } from "lucide-react";
import { ChannelLabel } from "@/features/chat";
import { useMe } from "@/shared/auth";
import { whenOf } from "@/shared/lib";
import { useUserName } from "@/shared/users";
import { Snippet } from "./Snippet";

const ICONS = { MESSAGE: MessageSquareText, DOCUMENT: Shapes, FILE: FileText };

/** What to show of a search result. */
export function HitText({ hit }: { hit: SearchHit }) {
  const me = useMe();
  const Icon = ICONS[hit.kind];
  return (
    <span className="flex min-w-0 flex-1 gap-3">
      <Icon size={16} aria-hidden className="mt-0.5 shrink-0 text-slate-500" />
      <span className="min-w-0 flex-1">
        <span className="flex gap-1.5 text-xs text-slate-500">
          <span className="truncate">
            {hit.authorId && <Author id={hit.authorId} />}
            {hit.kind !== "DOCUMENT" && (
              <>
                {" in "}
                <ChannelLabel channelId={hit.containerId} />
              </>
            )}
          </span>
          <time dateTime={hit.createdAt} className="ml-auto shrink-0">
            {whenOf(hit.createdAt, me.timezone)}
          </time>
        </span>
        {hit.title && <span className="block truncate font-medium">{hit.title}</span>}
        {hit.snippet && hit.kind !== "FILE" && (
          <span className="line-clamp-3 break-words">
            <Snippet text={hit.snippet} />
          </span>
        )}
      </span>
    </span>
  );
}

function Author({ id }: { id: string }) {
  return <>{useUserName(id)}</>;
}
