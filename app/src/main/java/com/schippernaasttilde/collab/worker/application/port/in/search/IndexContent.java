package com.schippernaasttilde.collab.worker.application.port.in.search;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.UUID;

/** Keeps the search index up to date. Everything can be repeated, and may arrive late. */
@UseCase
public interface IndexContent {

  record IndexedMessage(
      UUID workspaceId, UUID messageId, UUID channelId, UUID authorId, String text, Instant at) {}

  record IndexedDocument(
      UUID workspaceId, UUID documentId, String title, String text, long version, Instant at) {}

  /**
   * @param containerId the channel, or the document when {@code inDocument}
   * @param uploadedBy null when unknown
   */
  record IndexedFile(
      UUID workspaceId,
      UUID assetId,
      UUID containerId,
      boolean inDocument,
      UUID uploadedBy,
      String fileName,
      Instant at) {}

  void onMessageCreated(IndexedMessage message);

  void onMessageEdited(UUID messageId, String text, Instant at);

  void onCanvasUpdated(IndexedDocument document);

  void onFileReady(IndexedFile file);

  /** A message, document, file or workspace, with everything in it. */
  void onRemoved(UUID id, Instant at);
}
