import type { Point } from "@collab/canvas-model";
import { useCallback, useState } from "react";
import { uploadFile } from "@/features/assets";
import { errorText, useApi } from "@/shared/api";
import { toast } from "@/shared/ui";
import { useEditor } from "./context";

const MAX_SIDE = 800;

/** Uploads pictures and puts them on the canvas once they are checked. */
export function useImages(workspaceId: string) {
  const api = useApi();
  const { session, commands } = useEditor();
  const [uploading, setUploading] = useState(0);

  const addImages = useCallback(
    (files: readonly File[], at: Point) => {
      if (session.readOnly()) return;
      const pictures = files.filter((it) => it.type.startsWith("image/"));
      if (pictures.length < files.length) toast("Only pictures can go on a canvas.");
      const owner = { workspaceId, ownerType: "DOCUMENT", ownerId: session.documentId } as const;
      pictures.forEach((file, i) => {
        setUploading((it) => it + 1);
        uploadFile(api, owner, file)
          .then((asset) => {
            const [width, height] = [asset.width ?? 400, asset.height ?? 300];
            const scale = Math.min(1, MAX_SIDE / Math.max(width, height));
            const size = { width: Math.round(width * scale), height: Math.round(height * scale) };
            const placed = commands.image(asset.id, file.name, {
              x: Math.round(at.x - size.width / 2) + i * 20,
              y: Math.round(at.y - size.height / 2) + i * 20,
              ...size,
            });
            if (!placed) toast(`${file.name} was not added: you can only look at this canvas now.`);
          })
          .catch((error: unknown) => toast(`${file.name}: ${errorText(error)}`))
          .finally(() => setUploading((it) => it - 1));
      });
    },
    [api, commands, session, workspaceId],
  );
  return { addImages, uploading };
}
