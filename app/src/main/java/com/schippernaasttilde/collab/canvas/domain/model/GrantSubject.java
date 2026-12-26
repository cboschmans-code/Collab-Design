package com.schippernaasttilde.collab.canvas.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/** Who a grant is for: one person, the members of a channel, or the workspace. */
@ValueObject
public record GrantSubject(Type type, UUID id) {

  public enum Type {
    USER,
    CHANNEL,
    WORKSPACE
  }

  public static GrantSubject user(UserId id) {
    return new GrantSubject(Type.USER, id.value());
  }

  public boolean isUser() {
    return type == Type.USER;
  }

  public boolean isChannel() {
    return type == Type.CHANNEL;
  }
}
