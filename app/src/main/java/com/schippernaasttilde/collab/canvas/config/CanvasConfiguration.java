package com.schippernaasttilde.collab.canvas.config;

import com.schippernaasttilde.collab.canvas.application.service.AdmitToSyncHandler;
import com.schippernaasttilde.collab.canvas.application.service.CanvasPolicy;
import com.schippernaasttilde.collab.canvas.application.service.CleanUpExportsHandler;
import com.schippernaasttilde.collab.canvas.application.service.CommentChanges;
import com.schippernaasttilde.collab.canvas.application.service.CompleteExportHandler;
import com.schippernaasttilde.collab.canvas.application.service.CreateDocumentHandler;
import com.schippernaasttilde.collab.canvas.application.service.DeleteCommentHandler;
import com.schippernaasttilde.collab.canvas.application.service.DeleteDocumentHandler;
import com.schippernaasttilde.collab.canvas.application.service.DocumentAnnouncer;
import com.schippernaasttilde.collab.canvas.application.service.DocumentViews;
import com.schippernaasttilde.collab.canvas.application.service.DuplicateDocumentHandler;
import com.schippernaasttilde.collab.canvas.application.service.EditCommentHandler;
import com.schippernaasttilde.collab.canvas.application.service.ExportOutcomes;
import com.schippernaasttilde.collab.canvas.application.service.ExportPolicy;
import com.schippernaasttilde.collab.canvas.application.service.FailExportHandler;
import com.schippernaasttilde.collab.canvas.application.service.ForgetMemberHandler;
import com.schippernaasttilde.collab.canvas.application.service.NameVersionHandler;
import com.schippernaasttilde.collab.canvas.application.service.NewDocuments;
import com.schippernaasttilde.collab.canvas.application.service.QueryCanvasSettingsHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryCommentsHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryDocumentsHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryExportsHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryGrantsHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryStatesHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryThumbnailsHandler;
import com.schippernaasttilde.collab.canvas.application.service.QueryVersionsHandler;
import com.schippernaasttilde.collab.canvas.application.service.RecordThumbnailHandler;
import com.schippernaasttilde.collab.canvas.application.service.RenameDocumentHandler;
import com.schippernaasttilde.collab.canvas.application.service.ReplaceGrantsHandler;
import com.schippernaasttilde.collab.canvas.application.service.ReplyToThreadHandler;
import com.schippernaasttilde.collab.canvas.application.service.RequestExportHandler;
import com.schippernaasttilde.collab.canvas.application.service.ResolveThreadHandler;
import com.schippernaasttilde.collab.canvas.application.service.SaveStateHandler;
import com.schippernaasttilde.collab.canvas.application.service.SetCollaborationHandler;
import com.schippernaasttilde.collab.canvas.application.service.SnapshotWriter;
import com.schippernaasttilde.collab.canvas.application.service.StartThreadHandler;
import com.schippernaasttilde.collab.canvas.application.service.StoreSnapshotHandler;
import com.schippernaasttilde.collab.canvas.application.service.TransferOwnershipHandler;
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
  NewDocuments.class,
  CommentChanges.class,
  SnapshotWriter.class,
  CreateDocumentHandler.class,
  RenameDocumentHandler.class,
  DuplicateDocumentHandler.class,
  DeleteDocumentHandler.class,
  TransferOwnershipHandler.class,
  ReplaceGrantsHandler.class,
  ForgetMemberHandler.class,
  SetCollaborationHandler.class,
  StoreSnapshotHandler.class,
  SaveStateHandler.class,
  NameVersionHandler.class,
  StartThreadHandler.class,
  ReplyToThreadHandler.class,
  EditCommentHandler.class,
  DeleteCommentHandler.class,
  ResolveThreadHandler.class,
  RequestExportHandler.class,
  CompleteExportHandler.class,
  FailExportHandler.class,
  RecordThumbnailHandler.class,
  QueryGrantsHandler.class,
  QueryCanvasSettingsHandler.class,
  QueryStatesHandler.class,
  QueryVersionsHandler.class,
  QueryCommentsHandler.class,
  QueryExportsHandler.class,
  QueryThumbnailsHandler.class,
  CleanUpExportsHandler.class,
  AdmitToSyncHandler.class,
  QueryDocumentsHandler.class,
  ExportOutcomes.class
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
