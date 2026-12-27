package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The table of documents, with who they are shared with. */
public interface DocumentRecords {

  /** Also finds deleted documents. */
  Optional<DocumentRecord> findById(UUID id);

  /** Until the transaction ends, others who call this for the same document wait. */
  Optional<DocumentRecord> findAndLock(UUID id);

  /** Writes at once, because rows of other tables refer to it. */
  void save(DocumentRecord document);
}
