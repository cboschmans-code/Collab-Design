package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** What a client may subscribe to. */
sealed interface Destination {

  record Channel(UUID id) implements Destination {}

  record Presence(UUID workspaceId) implements Destination {}

  /** The caller's own queues, which Spring keeps apart per user. */
  record Own() implements Destination {}

  Pattern CHANNEL = Pattern.compile("/topic/channels/([0-9a-f-]{36})");
  Pattern PRESENCE = Pattern.compile("/topic/workspaces/([0-9a-f-]{36})/presence");
  Set<String> OWN = Set.of("/user/queue/events", "/user/queue/acks");

  /** Empty for everything else, such as another user's queue or a pattern. */
  static Optional<Destination> parse(String destination) {
    if (destination == null) {
      return Optional.empty();
    }
    if (OWN.contains(destination)) {
      return Optional.of(new Own());
    }
    try {
      var channel = CHANNEL.matcher(destination);
      if (channel.matches()) {
        return Optional.of(new Channel(UUID.fromString(channel.group(1))));
      }
      var presence = PRESENCE.matcher(destination);
      return presence.matches()
          ? Optional.of(new Presence(UUID.fromString(presence.group(1))))
          : Optional.empty();
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
