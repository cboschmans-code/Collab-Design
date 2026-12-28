package com.schippernaasttilde.collab.canvas.domain.factory;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new export its id and time. */
@Factory
public class CanvasExportFactory {

  private final IdGenerator ids;
  private final Clock clock;

  public CanvasExportFactory(IdGenerator ids, Clock clock) {
    this.ids = ids;
    this.clock = clock;
  }

  /**
   * @param page null for the first one
   */
  public CanvasExport request(
      CanvasDocument document, ExportFormat format, PageId page, UserId by) {
    return CanvasExport.request(
        new ExportId(ids.next()), document, format, page, by, clock.instant());
  }
}
