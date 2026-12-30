package com.schippernaasttilde.collab.worker.application.port.in.canvasrender;

import com.schippernaasttilde.collab.shared.usecase.UseCase;

/** Makes the thumbnail that has waited longest. One that fails is tried again later. */
@UseCase
public interface MakeNextThumbnail {

  /**
   * @return whether there was one to make
   */
  boolean makeNext();
}
