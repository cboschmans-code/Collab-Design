package com.schippernaasttilde.collab.messaging.adapter.in.redis;

import java.util.UUID;

/** Someone may have lost access: their open subscriptions have to be checked again. */
public record AccessChanged(UUID userId) {}
