import { FileText, X } from "lucide-react";
import { errorText } from "@/shared/api";
import { bytesText } from "@/shared/lib";
import { IconButton } from "@/shared/ui";
import type { Upload } from "./uploads";

/** The files that go with the message that is being written. */
export function UploadList({
  uploads,
  onRemove,
}: {
  uploads: Upload[];
  onRemove: (upload: Upload) => void;
}) {
  if (uploads.length === 0) return null;
  return (
    <ul aria-label="Files to send" className="flex flex-wrap gap-2 p-2">
      {uploads.map((it) => (
        <li
          key={it.key}
          className={`relative flex max-w-72 items-center gap-2 overflow-hidden rounded-md border py-1 pr-1 pl-2 text-sm ${
            it.state === "failed" ? "border-red-300 bg-red-50" : "border-slate-200 bg-slate-50"
          }`}
        >
          <FileText size={18} aria-hidden className="shrink-0 text-slate-500" />
          <div className="min-w-0">
            <p className="truncate font-medium">{it.name}</p>
            <p className={`text-xs ${it.state === "failed" ? "text-red-700" : "text-slate-500"}`}>
              {statusText(it)}
            </p>
          </div>
          <IconButton label={`Remove ${it.name}`} onClick={() => onRemove(it)}>
            <X size={14} />
          </IconButton>
          {it.state === "uploading" && (
            <div
              role="progressbar"
              aria-label={`Uploading ${it.name}`}
              aria-valuenow={Math.round(it.progress * 100)}
              className="absolute bottom-0 left-0 h-0.5 bg-accent"
              style={{ width: `${it.progress * 100}%` }}
            />
          )}
        </li>
      ))}
    </ul>
  );
}

function statusText(upload: Upload): string {
  switch (upload.state) {
    case "uploading":
      return `Uploading… ${Math.round(upload.progress * 100)}%`;
    case "checking":
      return "Scanning…";
    case "ready":
      return bytesText(upload.size);
    case "failed":
      return errorText(upload.error);
  }
}
