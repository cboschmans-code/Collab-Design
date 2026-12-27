package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRetention;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;

/** Deletes files before the rows that name them, so that a crash leaves nothing behind. */
@Service
class DocumentPurge {

  private final DocumentRetention documents;

  DocumentPurge(DocumentRetention documents) {
    this.documents = documents;
  }

  @UseCaseTransaction
  List<DocumentRetention.Expired> deletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, int limit, Consumer<List<String>> deleteObjects) {
    return purge(documents.deletedBefore(cutoff, skipWorkspaces, limit), deleteObjects);
  }

  @UseCaseTransaction
  List<DocumentRetention.Expired> ofWorkspace(
      UUID workspaceId, int limit, Consumer<List<String>> deleteObjects) {
    return purge(documents.ofWorkspace(workspaceId, limit), deleteObjects);
  }

  @UseCaseTransaction
  int comments(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    return documents.purgeComments(cutoff, skipWorkspaces, limit);
  }

  private List<DocumentRetention.Expired> purge(
      List<DocumentRetention.Expired> batch, Consumer<List<String>> deleteObjects) {
    var keys = batch.stream().flatMap(it -> it.objectKeys().stream()).toList();
    if (!keys.isEmpty()) {
      deleteObjects.accept(keys);
    }
    documents.purge(batch.stream().map(DocumentRetention.Expired::id).toList());
    return batch;
  }
}
