package com.schippernaasttilde.collab.messaging.domain.model;

/** PostgreSQL refuses the NUL character and halves of surrogate pairs, which JSON can contain. */
final class StorableText {

  private StorableText() {}

  static boolean isStorable(String text) {
    return text.codePoints()
        .noneMatch(it -> it == 0 || Character.getType(it) == Character.SURROGATE);
  }
}
