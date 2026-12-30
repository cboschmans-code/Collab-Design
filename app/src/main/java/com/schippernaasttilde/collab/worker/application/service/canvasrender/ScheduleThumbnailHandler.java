package com.schippernaasttilde.collab.worker.application.service.canvasrender;

import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.ScheduleThumbnailUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.ScheduleThumbnailUseCase.ScheduleThumbnail;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.DueThumbnail;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.ThumbnailSchedule;

public class ScheduleThumbnailHandler implements ScheduleThumbnailUseCase {

  private final ThumbnailSchedule schedule;

  public ScheduleThumbnailHandler(ThumbnailSchedule schedule) {
    this.schedule = schedule;
  }

  @Override
  public void handle(ScheduleThumbnail command) {
    schedule.add(new DueThumbnail(command.workspaceId(), command.documentId()));
  }
}
