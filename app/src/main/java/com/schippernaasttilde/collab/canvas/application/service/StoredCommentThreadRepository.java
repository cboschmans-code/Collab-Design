package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.CommentThreadRecords;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;
import com.schippernaasttilde.collab.canvas.domain.repository.CommentThreadRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredCommentThreadRepository implements CommentThreadRepository {

  private final CommentThreadRecords records;

  StoredCommentThreadRepository(CommentThreadRecords records) {
    this.records = records;
  }

  @Override
  public Optional<CommentThread> findAndLock(CommentId id) {
    return records.findAndLock(id.value()).map(CommentThreadRecordMapper::toDomain);
  }

  @Override
  public void save(CommentThread commentThread) {
    records.save(CommentThreadRecordMapper.toRecord(commentThread));
  }
}
