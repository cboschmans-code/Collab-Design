package com.schippernaasttilde.collab.messaging.domain.model;

import java.util.Set;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Who a text addresses.
 *
 * @param everyone it says @here or @channel
 */
@ValueObject
public record Mentions(Set<UserId> users, boolean everyone) {}
