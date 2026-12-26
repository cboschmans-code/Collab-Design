package com.schippernaasttilde.collab.worker.domain.model.assetprocessing;

import org.jmolecules.ddd.annotation.ValueObject;

/** In pixels, the way people see it: after the rotation a camera asked for. */
@ValueObject
public record ImageSize(int width, int height) {

  public long pixels() {
    return (long) width * height;
  }
}
