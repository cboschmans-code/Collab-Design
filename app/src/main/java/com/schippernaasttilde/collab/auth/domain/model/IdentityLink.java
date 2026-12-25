package com.schippernaasttilde.collab.auth.domain.model;

import org.jmolecules.ddd.annotation.ValueObject;

/** Who a user is at the identity provider. Unlike the email address, this never changes. */
@ValueObject
public record IdentityLink(String issuer, String subject) {
  public IdentityLink {
    if (issuer.isBlank() || subject.isBlank()) {
      throw new IllegalArgumentException("An identity link needs an issuer and a subject");
    }
  }
}
