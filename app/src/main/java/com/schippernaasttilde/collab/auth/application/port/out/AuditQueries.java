package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import java.util.List;
import java.util.UUID;

public interface AuditQueries {

  /** Newest first, starting after the given entry when there is one. */
  List<AuditEntryView> entries(UUID workspaceId, String action, UUID before, int limit);
}
