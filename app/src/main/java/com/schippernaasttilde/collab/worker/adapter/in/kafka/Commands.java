package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import com.schippernaasttilde.collab.shared.kafka.PoisonRecordException;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;

/** For commands that we make of a message. */
final class Commands {

  private Commands() {}

  /** A message that misses something will not get better: it goes to the dead-letter topic. */
  static <T> T complete(Validation<Seq<InvalidField>, T> command) {
    return command
        .toEither()
        .getOrElseThrow(fields -> new PoisonRecordException("Incomplete: " + fields));
  }
}
