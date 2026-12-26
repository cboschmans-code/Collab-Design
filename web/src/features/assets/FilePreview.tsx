import type { Asset } from "@collab/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { Download } from "lucide-react";
import { useState } from "react";
import { useCurrentWorkspace } from "@/features/workspaces";
import { errorText, unwrap, useApi } from "@/shared/api";
import { assetsKeys, downloadAsset, useThumbnail } from "@/shared/assets";
import { useMe } from "@/shared/auth";
import { bytesText, dateTimeOf } from "@/shared/lib";
import { Button, Modal, toast } from "@/shared/ui";
import { useUserName } from "@/shared/users";

export function FilePreview({ asset, onClose }: { asset: Asset; onClose: () => void }) {
  const api = useApi();
  const me = useMe();
  const queryClient = useQueryClient();
  const workspace = useCurrentWorkspace();
  const uploader = useUserName(asset.uploadedBy);
  const { data: src } = useThumbnail(asset.hasThumbnail ? asset.id : null, 1024);
  const [deleting, setDeleting] = useState(false);
  const isAdmin = workspace?.role === "OWNER" || workspace?.role === "ADMIN";

  async function remove() {
    try {
      await unwrap(
        api.assets.DELETE("/api/v1/assets/{id}", { params: { path: { id: asset.id } } }),
      );
      queryClient.setQueryData(assetsKeys.byId(asset.id), null);
      onClose();
    } catch (error) {
      toast(errorText(error));
    }
  }

  return (
    <Modal title={asset.fileName} onClose={onClose} wide={asset.hasThumbnail}>
      {src && (
        <img
          src={src}
          alt={`Preview of ${asset.fileName}`}
          className="max-h-[60dvh] self-center rounded border border-slate-200 object-contain"
        />
      )}
      <p className="text-sm text-slate-600">
        {bytesText(asset.sizeBytes)}, from {uploader} on {dateTimeOf(asset.createdAt, me.timezone)}
      </p>
      {deleting ? (
        <div className="flex flex-wrap items-center justify-end gap-2">
          <p className="mr-auto text-sm">Nobody can open it any more. This cannot be undone.</p>
          <Button onClick={() => setDeleting(false)}>Cancel</Button>
          <Button look="danger" onClick={() => void remove()}>
            Delete file
          </Button>
        </div>
      ) : (
        <div className="flex justify-end gap-2">
          {(isAdmin || asset.uploadedBy === me.id) && (
            <Button onClick={() => setDeleting(true)}>Delete</Button>
          )}
          <Button
            look="primary"
            className="flex items-center gap-1.5"
            onClick={() => {
              downloadAsset(api, asset.id).catch((error: unknown) => toast(errorText(error)));
            }}
          >
            <Download size={16} /> Download
          </Button>
        </div>
      )}
    </Modal>
  );
}
