package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveAccess;
import com.schippernaasttilde.collab.canvas.application.port.out.AccessCache;
import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** In both roles: search in the worker module needs it. */
@Service
class AccessService implements ResolveAccess {

  private final DocumentRepository documents;
  private final DocumentGate gate;
  private final DocumentQueries queries;
  private final WorkspaceMembership workspaces;
  private final ChannelMembership channels;
  private final AccessCache cache;

  AccessService(
      DocumentRepository documents,
      DocumentGate gate,
      DocumentQueries queries,
      WorkspaceMembership workspaces,
      ChannelMembership channels,
      AccessCache cache) {
    this.documents = documents;
    this.gate = gate;
    this.queries = queries;
    this.workspaces = workspaces;
    this.channels = channels;
    this.cache = cache;
  }

  @Override
  @Transactional(readOnly = true)
  public DocumentAccessLevel accessOf(UUID userId, UUID documentId) {
    return accessOf(List.of(userId), documentId).get(userId);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, DocumentAccessLevel> accessOf(Collection<UUID> userIds, UUID documentId) {
    var answers = new HashMap<UUID, DocumentAccessLevel>();
    userIds.forEach(it -> answers.put(it, DocumentAccessLevel.NONE));
    documents
        .findById(new DocumentId(documentId))
        .ifPresent(document ->
            workspaces
                .rolesOf(
                    answers.keySet().stream().map(UserId::new).toList(), document.workspaceId())
                .forEach((user, role) ->
                    answers.put(
                        user.value(),
                        DocumentAccessLevel.valueOf(gate.level(document, user, role).name()))));
    return answers;
  }

  @Override
  public Set<UUID> readableDocumentIds(UUID userId, UUID workspaceId) {
    return cache
        .readableDocuments(userId, workspaceId)
        .orElseGet(() -> {
          var readable =
              Readers.find(workspaces, channels, userId, workspaceId)
                  .map(queries::readableIds)
                  .orElseGet(Set::of);
          cache.storeReadableDocuments(userId, workspaceId, readable);
          return readable;
        });
  }
}
