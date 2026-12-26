import type { Asset, SearchHit } from "@collab/api-client";
import { type ReactNode, useState } from "react";
import { useNavigate } from "react-router";
import { FilePreview } from "@/features/assets";
import { ApiError, errorText, unwrap, useApi } from "@/shared/api";
import { toast } from "@/shared/ui";

/** Goes to a result, or shows it when it is a file. Put `preview` on the page. */
export function useOpenHit(slug: string): {
  open: (hit: SearchHit) => void;
  preview: ReactNode;
} {
  const api = useApi();
  const navigate = useNavigate();
  const [asset, setAsset] = useState<Asset | null>(null);

  function open({ kind, id, containerId }: SearchHit) {
    switch (kind) {
      case "MESSAGE":
        void navigate(`/w/${slug}/c/${containerId}?m=${id}`);
        break;
      case "DOCUMENT":
        void navigate(`/w/${slug}/canvas/${id}`);
        break;
      case "FILE":
        unwrap(api.assets.GET("/api/v1/assets/{id}", { params: { path: { id } } })).then(
          (found) => {
            if (found.status === "READY") setAsset(found);
            else toast(errorText(new ApiError(404, { code: "ASSET_NOT_FOUND" })));
          },
          (error: unknown) => toast(errorText(error)),
        );
    }
  }

  return {
    open,
    preview: asset && <FilePreview asset={asset} onClose={() => setAsset(null)} />,
  };
}
