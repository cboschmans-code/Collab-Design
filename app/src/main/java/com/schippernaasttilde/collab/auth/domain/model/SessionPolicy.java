package com.schippernaasttilde.collab.auth.domain.model;

import java.time.Duration;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How long things last.
 *
 * @param timeToLive of a session, counted from its last use
 * @param identityCheckInterval how often a refresh also asks Keycloak
 */
@ValueObject
public record SessionPolicy(Duration timeToLive, Duration identityCheckInterval) {

  /** Two tabs may refresh at the same moment. */
  public static final Duration GRACE_WINDOW = Duration.ofSeconds(10);

  /** How long a session keeps working after its last check while Keycloak does not answer. */
  public static final Duration MAX_WITHOUT_IDENTITY_CHECK = Duration.ofHours(1);
}
