package com.schippernaasttilde.collab.canvas.domain.model;

import java.time.Instant;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record Grant(GrantSubject subject, GrantRole role, UserId grantedBy, Instant grantedAt) {}
