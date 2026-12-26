import type { NewCanvasExport } from "@collab/api-client";
import { useState } from "react";
import { errorText } from "@/shared/api";
import { startDownload } from "@/shared/lib";
import { Button, Modal, SelectField, toast } from "@/shared/ui";
import { useEditorState, useView } from "./context";
import { useExport, useRequestExport } from "./exportQueries";

const SCALES = [0.5, 1, 2, 3, 4];

export function ExportDialog({
  exportId,
  onExport,
  onClose,
}: {
  /** One that was asked for. It is kept outside, so that one can close this and come back. */
  exportId: string | null;
  onExport: (exportId: string | null) => void;
  onClose: () => void;
}) {
  return (
    <Modal title="Export" onClose={onClose}>
      {exportId ? (
        <Progress exportId={exportId} onAgain={() => onExport(null)} />
      ) : (
        <Choices onExport={onExport} />
      )}
    </Modal>
  );
}

function Choices({ onExport }: { onExport: (exportId: string) => void }) {
  const { view } = useView();
  const current = useEditorState((it) => it.pageId);
  const request = useRequestExport();
  const [format, setFormat] = useState<NewCanvasExport["format"]>("png");
  const [pageId, setPageId] = useState(current);
  const [scale, setScale] = useState(1);
  return (
    <>
      <SelectField
        label="Kind of file"
        value={format}
        onChange={(event) => setFormat(event.target.value as typeof format)}
      >
        <option value="png">PNG picture</option>
        <option value="pdf">PDF document</option>
      </SelectField>
      <SelectField
        label="Page"
        value={pageId ?? ""}
        onChange={(event) => setPageId(event.target.value)}
      >
        {view.pages.map(({ id, name }) => (
          <option key={id} value={id}>
            {name}
          </option>
        ))}
      </SelectField>
      <SelectField
        label="Size"
        value={scale}
        onChange={(event) => setScale(Number(event.target.value))}
      >
        {SCALES.map((it) => (
          <option key={it} value={it}>
            {it * 100}%
          </option>
        ))}
      </SelectField>
      {request.isError && (
        <p role="alert" className="text-sm text-red-700">
          {errorText(request.error)}
        </p>
      )}
      <Button
        look="primary"
        className="self-end"
        disabled={request.isPending}
        onClick={() =>
          request.mutate({ format, scale, ...(pageId && { pageId }) }, { onSuccess: onExport })
        }
      >
        {request.isPending ? "Saving the canvas…" : "Export"}
      </Button>
    </>
  );
}

function Progress({ exportId, onAgain }: { exportId: string; onAgain: () => void }) {
  const { data, error, refetch } = useExport(exportId);
  const [isStarting, setStarting] = useState(false);

  /** A link works for five minutes only, so take a new one. */
  async function download() {
    setStarting(true);
    const url = (await refetch()).data?.download?.url;
    setStarting(false);
    if (url) startDownload(url);
    else toast("The download did not start. Try again.");
  }

  if (data?.status === "COMPLETED") {
    return (
      <>
        <p role="status">Your file is ready.</p>
        <div className="flex justify-end gap-2">
          <Button onClick={onAgain}>Export something else</Button>
          <Button look="primary" disabled={isStarting} onClick={() => void download()}>
            Download
          </Button>
        </div>
      </>
    );
  }
  if (data?.status === "FAILED" || (error && !data)) {
    return (
      <>
        <p role="alert" className="text-red-700">
          {data ? "The export did not work." : errorText(error)}
        </p>
        <Button className="self-end" onClick={onAgain}>
          Try again
        </Button>
      </>
    );
  }
  return (
    <p role="status">
      Your file is being made. You can close this and go on. Open it again to see whether it is
      ready.
    </p>
  );
}
