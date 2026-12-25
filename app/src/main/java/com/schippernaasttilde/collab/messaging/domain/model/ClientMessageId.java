package com.schippernaasttilde.collab.messaging.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/** Made by the client, so that a repeated send is recognised. */
@ValueObject
public record ClientMessageId(UUID value) {}
