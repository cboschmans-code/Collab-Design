package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import java.util.UUID;

public interface AuditLog {
  void record(UUID workspaceId, AuditEntryView entry);
}
