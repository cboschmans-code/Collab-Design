package com.schippernaasttilde.collab.canvas.domain.repository;

import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface CommentThreadRepository {

  /** Until the transaction ends, others who call this for the same thread wait. */
  Optional<CommentThread> findAndLock(CommentId id);

  void save(CommentThread thread);
}
