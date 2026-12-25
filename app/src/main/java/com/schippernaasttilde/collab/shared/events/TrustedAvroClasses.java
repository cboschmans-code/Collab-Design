package com.schippernaasttilde.collab.shared.events;

import com.schippernaasttilde.collab.events.EventHeader;
import org.apache.avro.util.ClassSecurityValidator;

/**
 * Avro only loads classes that are on a list, because a schema can name any class. Without our
 * generated events on it, no event can be sent or read.
 */
public final class TrustedAvroClasses {

  private TrustedAvroClasses() {}

  /** For the whole JVM. */
  public static void register() {
    var events = EventHeader.class.getPackageName();
    ClassSecurityValidator.setGlobal(
        ClassSecurityValidator.composite(
            ClassSecurityValidator.DEFAULT, type -> type.getPackageName().equals(events)));
  }
}
