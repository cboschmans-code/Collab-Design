package com.schippernaasttilde.collab.assets.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record WorkspaceId(UUID value) {}
