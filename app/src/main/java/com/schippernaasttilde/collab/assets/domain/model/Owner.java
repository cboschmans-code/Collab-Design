package com.schippernaasttilde.collab.assets.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/** What a file belongs to. It decides who may see the file. */
@ValueObject
public record Owner(OwnerKind kind, UUID id) {}
