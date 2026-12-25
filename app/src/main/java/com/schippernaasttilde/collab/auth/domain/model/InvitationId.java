package com.schippernaasttilde.collab.auth.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record InvitationId(UUID value) {}
