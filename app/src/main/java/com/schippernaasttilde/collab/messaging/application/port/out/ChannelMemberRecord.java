package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import java.util.UUID;

/** Someone in a channel, as stored. */
public record ChannelMemberRecord(UUID userId, ChannelView.Role role, boolean muted) {}
