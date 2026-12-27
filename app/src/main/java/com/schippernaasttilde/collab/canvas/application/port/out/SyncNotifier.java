package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Set;
import java.util.UUID;

/** Tells canvas sync, once the transaction has been committed. It can miss this. */
public interface SyncNotifier {

  void accessChanged(UUID documentId, Set<UUID> users);

  void accessChangedForEveryone(UUID documentId);

  void renamed(UUID documentId, String title);

  void deleted(UUID documentId);

  /** Something in this thread, or the thread is new or gone. */
  void commentChanged(UUID documentId, UUID threadId);

  void thumbnailUpdated(UUID documentId, long snapshotVersion);

  void collaborationChanged(UUID workspaceId, boolean enabled);
}
