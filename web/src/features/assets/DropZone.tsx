import { type DragEvent, type ReactNode, useRef, useState } from "react";

/** A part of the page to drop files on. */
export function DropZone({
  enabled,
  label,
  onFiles,
  className,
  children,
}: {
  enabled: boolean;
  label: string;
  onFiles: (files: File[]) => void;
  className: string;
  children: ReactNode;
}) {
  const [over, setOver] = useState(false);
  // Moving over a child leaves the parent, so count.
  const depth = useRef(0);
  const hasFiles = (event: DragEvent) => enabled && event.dataTransfer.types.includes("Files");
  return (
    <div
      className={`relative ${className}`}
      onDragEnter={(event) => {
        if (!hasFiles(event)) return;
        depth.current++;
        setOver(true);
      }}
      onDragLeave={(event) => {
        if (hasFiles(event) && --depth.current <= 0) setOver(false);
      }}
      onDragOver={(event) => {
        if (hasFiles(event)) event.preventDefault();
      }}
      onDrop={(event) => {
        depth.current = 0;
        setOver(false);
        if (!hasFiles(event)) return;
        event.preventDefault();
        onFiles([...event.dataTransfer.files]);
      }}
    >
      {children}
      {over && (
        <div className="pointer-events-none absolute inset-2 z-20 flex items-center justify-center rounded-lg border-2 border-dashed border-accent bg-accent-soft/90 font-medium text-accent">
          {label}
        </div>
      )}
    </div>
  );
}
