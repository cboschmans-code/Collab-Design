package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CompleteExportUseCase;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;

public class CompleteExportHandler implements CompleteExportUseCase {

  private final ExportOutcomes outcomes;

  public CompleteExportHandler(ExportOutcomes outcomes) {
    this.outcomes = outcomes;
  }

  @Override
  @UseCaseTransaction
  public void handle(CompleteExport command) {
    outcomes.complete(command.exportId(), command.objectKey());
  }
}
