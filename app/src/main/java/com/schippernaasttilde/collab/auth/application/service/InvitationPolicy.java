package com.schippernaasttilde.collab.auth.application.service;

import java.time.Duration;

/** How long an invitation can be accepted. */
public record InvitationPolicy(Duration timeToLive) {}
