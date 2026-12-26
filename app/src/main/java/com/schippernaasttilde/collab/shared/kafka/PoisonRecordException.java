package com.schippernaasttilde.collab.shared.kafka;

/** For a record that no retry can help: it goes to the dead-letter topic at once. */
public class PoisonRecordException extends RuntimeException {

  public PoisonRecordException(String message) {
    super(message);
  }
}
