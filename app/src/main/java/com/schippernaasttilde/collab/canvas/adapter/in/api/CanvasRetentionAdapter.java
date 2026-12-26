package com.schippernaasttilde.collab.canvas.adapter.in.api;

import com.schippernaasttilde.collab.canvas.CanvasRetention;
import com.schippernaasttilde.collab.canvas.application.port.in.RetainCanvas;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

@Component
class CanvasRetentionAdapter implements CanvasRetention {

  private final RetainCanvas retention;

  CanvasRetentionAdapter(RetainCanvas retention) {
    this.retention = retention;
  }

  @Override
  public Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects) {
    return retention.purgeDeletedBefore(cutoff, skipWorkspaces, deleteObjects);
  }

  @Override
  public int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects) {
    return retention.purgeWorkspace(workspaceId, deleteObjects);
  }
}
