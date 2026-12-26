package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import java.util.UUID;

/**
 * Reaches connected clients on every instance. Inside a transaction, only after it commits. May
 * fail without a trace for the caller: clients catch up when they reconnect.
 */
public interface LiveEventBroadcaster {

  void toChannel(UUID channelId, LiveEvent event);

  void toUser(UUID userId, LiveEvent event);

  void toWorkspace(UUID workspaceId, LiveEvent event);
}
