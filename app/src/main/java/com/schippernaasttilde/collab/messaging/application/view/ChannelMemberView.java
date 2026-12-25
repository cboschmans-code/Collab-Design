package com.schippernaasttilde.collab.messaging.application.view;

import java.time.Instant;
import java.util.UUID;

public record ChannelMemberView(UUID userId, ChannelView.Role role, Instant joinedAt) {}
