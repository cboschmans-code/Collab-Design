package com.schippernaasttilde.collab.worker.application.service.assetprocessing;

import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.GiveUpOnAssetUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.GiveUpOnAssetUseCase.GiveUpOnAsset;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.JobResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ProcessedAsset;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ProcessedAsset.Outcome;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GiveUpOnAssetHandler implements GiveUpOnAssetUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(GiveUpOnAssetHandler.class);

  private final JobResultPublisher results;

  public GiveUpOnAssetHandler(JobResultPublisher results) {
    this.results = results;
  }

  @Override
  public void handle(GiveUpOnAsset command) {
    LOG.warn("Asset {} could not be scanned", command.assetId());
    results.publish(
        new ProcessedAsset(
            command.workspaceId(),
            command.assetId(),
            command.ownerId(),
            Outcome.FAILED,
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty()));
  }
}
