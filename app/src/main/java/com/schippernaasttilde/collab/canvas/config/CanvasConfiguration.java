package com.schippernaasttilde.collab.canvas.config;

import com.schippernaasttilde.collab.canvas.application.service.AdmitToSyncHandler;
import com.schippernaasttilde.collab.canvas.application.service.CanvasPolicy;
import com.schippernaasttilde.collab.canvas.application.service.DocumentAnnouncer;
import com.schippernaasttilde.collab.canvas.application.service.DocumentViews;
import com.schippernaasttilde.collab.canvas.application.service.ExportOutcomes;
import com.schippernaasttilde.collab.canvas.application.service.ExportPolicy;
import com.schippernaasttilde.collab.canvas.application.service.ManageCanvasSettingsHandler;
import com.schippernaasttilde.collab.canvas.application.service.ManageCommentsHandler;
import com.schippernaasttilde.collab.canvas.application.service.ManageDocumentsHandler;
import com.schippernaasttilde.collab.canvas.application.service.ManageExportsHandler;
import com.schippernaasttilde.collab.canvas.application.service.ManageThumbnailsHandler;
import com.schippernaasttilde.collab.canvas.application.service.ManageVersionsHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryDocumentsHandler;
import com.schippernaasttilde.collab.canvas.application.service.ShareDocumentsHandler;
import com.schippernaasttilde.collab.canvas.application.service.StoreSnapshotsHandler;
import com.schippernaasttilde.collab.canvas.domain.factory.CanvasDocumentFactory;
import com.schippernaasttilde.collab.canvas.domain.factory.CanvasExportFactory;
import com.schippernaasttilde.collab.canvas.domain.factory.CommentThreadFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;

/**
 * What only the app role needs. The module API, for access checks, snapshots and retention, is
 * found by component scanning and exists in both roles.
 */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableConfigurationProperties(CanvasProperties.class)
@Import({
  DocumentViews.class,
  DocumentAnnouncer.class,
  CanvasDocumentFactory.class,
  CanvasExportFactory.class,
  CommentThreadFactory.class,
  ManageDocumentsHandler.class,
  ShareDocumentsHandler.class,
  AdmitToSyncHandler.class,
  StoreSnapshotsHandler.class,
  ManageVersionsHandler.class,
  ManageCanvasSettingsHandler.class,
  QueryDocumentsHandler.class,
  ManageCommentsHandler.class,
  ManageThumbnailsHandler.class,
  ExportOutcomes.class,
  ManageExportsHandler.class
})
class CanvasConfiguration {

  @Bean
  ExportPolicy exportPolicy(CanvasProperties properties) {
    return new ExportPolicy(properties.exportTimeout(), properties.exportKeepFor());
  }

  @Bean
  CanvasPolicy canvasPolicy(CanvasProperties properties) {
    return new CanvasPolicy(
        properties.stateSoftLimitBytes(),
        properties.stateHardLimitBytes(),
        properties.maxGrants(),
        properties.collaborationByDefault());
  }
}
