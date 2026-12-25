package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AttachmentValidator {

  /** Those that {@code userId} cannot attach to a message in this channel. */
  Set<UUID> refused(WorkspaceId workspaceId, UserId userId, ChannelId channelId, List<UUID> assets);
}
