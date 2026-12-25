package com.schippernaasttilde.collab.shared.domain;

import java.util.ArrayList;
import java.util.List;

/** Base type for aggregates: collects domain events until the application service drains them. */
public abstract class DomainEvents<E> {

  private final List<E> events = new ArrayList<>();

  protected final void registerEvent(E event) {
    events.add(event);
  }

  /** Returns the collected events and forgets them. */
  public final List<E> drainEvents() {
    var drained = List.copyOf(events);
    events.clear();
    return drained;
  }
}
