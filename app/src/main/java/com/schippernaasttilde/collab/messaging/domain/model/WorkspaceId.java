package com.schippernaasttilde.collab.messaging.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record WorkspaceId(UUID value) {}
