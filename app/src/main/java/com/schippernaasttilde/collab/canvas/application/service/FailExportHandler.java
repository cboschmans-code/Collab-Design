package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.FailExportUseCase;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;

public class FailExportHandler implements FailExportUseCase {

  private final ExportOutcomes outcomes;

  public FailExportHandler(ExportOutcomes outcomes) {
    this.outcomes = outcomes;
  }

  @Override
  @UseCaseTransaction
  public void handle(FailExport command) {
    outcomes.fail(command.exportId(), command.reason());
  }
}
