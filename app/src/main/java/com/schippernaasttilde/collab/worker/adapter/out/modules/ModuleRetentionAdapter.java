package com.schippernaasttilde.collab.worker.adapter.out.modules;

import com.schippernaasttilde.collab.assets.AssetRetention;
import com.schippernaasttilde.collab.canvas.CanvasRetention;
import com.schippernaasttilde.collab.messaging.MessagingRetention;
import com.schippernaasttilde.collab.worker.application.port.out.retention.ModuleRetention;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class ModuleRetentionAdapter implements ModuleRetention {

  private final MessagingRetention messaging;
  private final AssetRetention assets;

  /** Missing until the canvas module is built. */
  private final ObjectProvider<CanvasRetention> canvas;

  ModuleRetentionAdapter(
      MessagingRetention messaging, AssetRetention assets, ObjectProvider<CanvasRetention> canvas) {
    this.messaging = messaging;
    this.assets = assets;
    this.canvas = canvas;
  }

  @Override
  public Map<UUID, Integer> purgeMessages(Instant deletedBefore, Set<UUID> skipWorkspaces) {
    return messaging.purgeDeletedBefore(deletedBefore, skipWorkspaces);
  }

  @Override
  public Map<UUID, Integer> purgeFiles(
      Instant deletedBefore, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects) {
    return assets.purgeDeletedBefore(deletedBefore, skipWorkspaces, deleteObjects);
  }

  @Override
  public Map<UUID, Integer> purgeDocuments(
      Instant deletedBefore, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects) {
    var documents = canvas.getIfAvailable();
    return documents == null
        ? Map.of()
        : documents.purgeDeletedBefore(deletedBefore, skipWorkspaces, deleteObjects);
  }

  @Override
  public Map<String, Integer> purgeWorkspace(
      UUID workspaceId, Consumer<List<String>> deleteObjects) {
    var purged = new LinkedHashMap<String, Integer>();
    purged.put("files", assets.purgeWorkspace(workspaceId, deleteObjects));
    canvas.ifAvailable(
        it -> purged.put("documents", it.purgeWorkspace(workspaceId, deleteObjects)));
    purged.put("messages", messaging.purgeWorkspace(workspaceId));
    return purged;
  }

  @Override
  public int expireStaleUploads(Instant announcedBefore) {
    return assets.expireStaleUploads(announcedBefore);
  }
}
