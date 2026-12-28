package com.schippernaasttilde.collab.auth.domain.model;

import java.time.Duration;
import org.jmolecules.ddd.annotation.ValueObject;

/** How long an invitation can be accepted. */
@ValueObject
public record InvitationPolicy(Duration timeToLive) {}
