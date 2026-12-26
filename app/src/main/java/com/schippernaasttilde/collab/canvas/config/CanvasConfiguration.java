package com.schippernaasttilde.collab.canvas.config;

import com.schippernaasttilde.collab.canvas.application.service.CanvasPolicy;
import com.schippernaasttilde.collab.canvas.application.service.CanvasSettingsService;
import com.schippernaasttilde.collab.canvas.application.service.CommentService;
import com.schippernaasttilde.collab.canvas.application.service.DocumentAnnouncer;
import com.schippernaasttilde.collab.canvas.application.service.DocumentQueryService;
import com.schippernaasttilde.collab.canvas.application.service.DocumentService;
import com.schippernaasttilde.collab.canvas.application.service.DocumentViews;
import com.schippernaasttilde.collab.canvas.application.service.ExportOutcomes;
import com.schippernaasttilde.collab.canvas.application.service.ExportPolicy;
import com.schippernaasttilde.collab.canvas.application.service.ExportService;
import com.schippernaasttilde.collab.canvas.application.service.SharingService;
import com.schippernaasttilde.collab.canvas.application.service.SnapshotService;
import com.schippernaasttilde.collab.canvas.application.service.SyncAdmissionService;
import com.schippernaasttilde.collab.canvas.application.service.ThumbnailService;
import com.schippernaasttilde.collab.canvas.application.service.VersionService;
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
  DocumentService.class,
  SharingService.class,
  SyncAdmissionService.class,
  SnapshotService.class,
  VersionService.class,
  CanvasSettingsService.class,
  DocumentQueryService.class,
  CommentService.class,
  ThumbnailService.class,
  ExportOutcomes.class,
  ExportService.class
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
