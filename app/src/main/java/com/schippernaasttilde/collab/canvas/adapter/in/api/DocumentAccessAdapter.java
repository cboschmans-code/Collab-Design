package com.schippernaasttilde.collab.canvas.adapter.in.api;

import com.schippernaasttilde.collab.canvas.DocumentAccess;
import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveAccess;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class DocumentAccessAdapter implements DocumentAccess {

  private final ResolveAccess access;

  DocumentAccessAdapter(ResolveAccess access) {
    this.access = access;
  }

  @Override
  public DocumentAccessLevel accessOf(UUID userId, UUID documentId) {
    return access.accessOf(userId, documentId);
  }

  @Override
  public Set<UUID> readableDocumentIds(UUID userId, UUID workspaceId) {
    return access.readableDocumentIds(userId, workspaceId);
  }
}
