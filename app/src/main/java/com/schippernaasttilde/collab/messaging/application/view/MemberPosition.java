package com.schippernaasttilde.collab.messaging.application.view;

import java.time.Instant;
import java.util.UUID;

/** Where a page of members ended. */
public record MemberPosition(Instant joinedAt, UUID userId) {}
