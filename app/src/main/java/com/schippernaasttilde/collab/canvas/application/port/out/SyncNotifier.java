package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.util.Set;

/** Tells canvas sync, once the transaction has been committed. It can miss this. */
public interface SyncNotifier {

  void accessChanged(DocumentId documentId, Set<UserId> users);

  void accessChangedForEveryone(DocumentId documentId);

  void renamed(DocumentId documentId, String title);

  void deleted(DocumentId documentId);

  void collaborationChanged(WorkspaceId workspaceId, boolean enabled);
}
