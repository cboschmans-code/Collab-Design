package com.schippernaasttilde.collab.worker.adapter.out.modules;

import com.schippernaasttilde.collab.canvas.DocumentAccess;
import com.schippernaasttilde.collab.messaging.ChannelAccess;
import com.schippernaasttilde.collab.messaging.ChannelDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ChannelNames;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ChannelNames.Channel;
import com.schippernaasttilde.collab.worker.application.port.out.search.ReadableContainers;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** In both roles. */
@Component
class ModuleContainers implements ReadableContainers, ChannelNames {

  private final ChannelAccess channels;
  private final ChannelDirectory names;

  /** Missing until the canvas module is built. */
  private final ObjectProvider<DocumentAccess> documents;

  ModuleContainers(
      ChannelAccess channels, ChannelDirectory names, ObjectProvider<DocumentAccess> documents) {
    this.channels = channels;
    this.names = names;
    this.documents = documents;
  }

  @Override
  public Set<UUID> of(UUID userId, UUID workspaceId) {
    var readable = new HashSet<>(channels.readableChannelIds(userId, workspaceId));
    documents.ifAvailable(it -> readable.addAll(it.readableDocumentIds(userId, workspaceId)));
    return readable;
  }

  @Override
  public Optional<Channel> find(UUID channelId) {
    return names.find(channelId).map(it -> new Channel(it.name(), it.dm()));
  }
}
