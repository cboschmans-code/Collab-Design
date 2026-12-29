package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.ForgetMemberUseCase;
import com.schippernaasttilde.collab.canvas.application.port.out.AccessCache;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;

public class ForgetMemberHandler implements ForgetMemberUseCase {

  private final DocumentRepository documents;
  private final DocumentQueries queries;
  private final AccessCache cache;

  public ForgetMemberHandler(
      DocumentRepository documents, DocumentQueries queries, AccessCache cache) {
    this.documents = documents;
    this.queries = queries;
    this.cache = cache;
  }

  /** Canvas sync hears from the auth module that someone left. */
  @Override
  @UseCaseTransaction
  public void handle(ForgetMember command) {
    var userId = command.userId();
    var workspaceId = command.workspaceId();
    for (var id : queries.sharedWith(userId, workspaceId)) {
      documents
          .findAndLock(new DocumentId(id))
          .filter(it -> it.forget(new UserId(userId), command.leftAt()))
          .ifPresent(documents::save);
    }
    cache.evict(userId, workspaceId);
  }
}
