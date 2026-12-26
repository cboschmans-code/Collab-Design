package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import com.schippernaasttilde.collab.worker.domain.model.canvasrender.DueThumbnail;
import java.util.Optional;

/**
 * Which canvases need a new thumbnail, and when. May forget some: the next edit brings them back.
 */
public interface ThumbnailSchedule {

  /**
   * @param handle for {@link #done} and {@link #failed}
   */
  record Turn(DueThumbnail thumbnail, String handle) {}

  /** Right away, or a minute after the last time. */
  void add(DueThumbnail thumbnail);

  /** Nobody else gets it for a while. When there is no answer by then, it is due again. */
  Optional<Turn> next();

  /** Does not remove a change that came in the meantime. */
  void done(Turn turn);

  /** Tries again later, but not forever. */
  void failed(Turn turn);
}
