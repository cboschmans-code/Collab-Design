package com.schippernaasttilde.collab.canvas.domain.repository;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface DocumentRepository {

  /** Also finds deleted documents. */
  Optional<CanvasDocument> findById(DocumentId id);

  /** Until the transaction ends, others who call this for the same document wait. */
  Optional<CanvasDocument> findAndLock(DocumentId id);

  void save(CanvasDocument document);
}
