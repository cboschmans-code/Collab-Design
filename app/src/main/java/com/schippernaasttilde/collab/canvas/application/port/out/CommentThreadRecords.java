package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The tables of comment threads and their comments. */
public interface CommentThreadRecords {

  /** Until the transaction ends, others who call this for the same thread wait. */
  Optional<CommentThreadRecord> findAndLock(UUID id);

  void save(CommentThreadRecord thread);
}
