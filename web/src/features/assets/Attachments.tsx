import type { Asset } from "@collab/api-client";
import { FileText } from "lucide-react";
import { useState } from "react";
import { useAssets, useThumbnail } from "@/shared/assets";
import { bytesText } from "@/shared/lib";
import { FilePreview } from "./FilePreview";

const LONGEST_SIDE = 256;

/** The files of a message. */
export function Attachments({ assetIds }: { assetIds: string[] }) {
  const assets = useAssets(assetIds);
  const [open, setOpen] = useState<Asset | null>(null);
  if (assetIds.length === 0) return null;
  return (
    <>
      <ul aria-label="Files" className="mt-1 flex flex-wrap items-start gap-2">
        {assets.map((asset, index) => (
          <li key={assetIds[index]}>
            {asset ? (
              <AttachmentButton asset={asset} onOpen={() => setOpen(asset)} />
            ) : (
              <p
                className="rounded-md border border-slate-200 px-3 py-2 text-sm text-slate-500"
                aria-busy={asset === undefined}
              >
                {asset === null ? "File removed" : "…"}
              </p>
            )}
          </li>
        ))}
      </ul>
      {open && <FilePreview asset={open} onClose={() => setOpen(null)} />}
    </>
  );
}

function AttachmentButton({ asset, onOpen }: { asset: Asset; onOpen: () => void }) {
  const { width, height } = asset;
  const isImage = asset.hasThumbnail && !!width && !!height;
  const { data: src } = useThumbnail(isImage ? asset.id : null, LONGEST_SIDE);
  if (isImage) {
    // The room is there before the picture, so the messages do not jump.
    const scale = Math.min(1, LONGEST_SIDE / Math.max(width, height));
    return (
      <button
        type="button"
        aria-label={`Open ${asset.fileName}`}
        onClick={onOpen}
        className="block overflow-hidden rounded-md border border-slate-200 bg-slate-100"
        style={{ width: Math.max(width * scale, 32), height: Math.max(height * scale, 32) }}
      >
        {src && <img src={src} alt={asset.fileName} className="size-full object-contain" />}
      </button>
    );
  }
  return (
    <button
      type="button"
      onClick={onOpen}
      className="flex max-w-72 items-center gap-2 rounded-md border border-slate-200 bg-white px-3 py-2 text-left text-sm hover:bg-slate-50"
    >
      <FileText size={22} aria-hidden className="shrink-0 text-slate-500" />
      <span className="min-w-0">
        <span className="block truncate font-medium">{asset.fileName}</span>
        <span className="text-xs text-slate-500">{bytesText(asset.sizeBytes)}</span>
      </span>
    </button>
  );
}
