package com.schippernaasttilde.collab.canvas.adapter.out.events;

import com.schippernaasttilde.collab.canvas.CanvasUpdated;
import com.schippernaasttilde.collab.canvas.CommentCreated;
import com.schippernaasttilde.collab.canvas.DocumentDeleted;
import com.schippernaasttilde.collab.canvas.DocumentShared;
import com.schippernaasttilde.collab.canvas.ExportRequested;
import com.schippernaasttilde.collab.shared.events.AvroMapping;
import com.schippernaasttilde.collab.shared.events.EventHeaders;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The Avro records have the same names as our events, so they are written out in full here. */
@Configuration(proxyBeanMethods = false)
class CanvasAvroMappings {

  @Bean
  AvroMapping<CanvasUpdated> canvasUpdatedToAvro() {
    return new AvroMapping<>(
        CanvasUpdated.class,
        it ->
            new com.schippernaasttilde.collab.events.CanvasUpdated(
                EventHeaders.of(it, it.workspaceId(), null),
                it.documentId(),
                it.title(),
                it.snapshotVersion(),
                it.plainText(),
                it.editorIds()));
  }

  @Bean
  AvroMapping<DocumentDeleted> documentDeletedToAvro() {
    return new AvroMapping<>(
        DocumentDeleted.class,
        it ->
            new com.schippernaasttilde.collab.events.DocumentDeleted(
                EventHeaders.of(it, it.workspaceId(), it.actorId()), it.documentId()));
  }

  @Bean
  AvroMapping<DocumentShared> documentSharedToAvro() {
    return new AvroMapping<>(
        DocumentShared.class,
        it ->
            new com.schippernaasttilde.collab.events.DocumentShared(
                EventHeaders.of(it, it.workspaceId(), it.sharedBy()),
                it.documentId(),
                it.title(),
                it.sharedBy(),
                it.newUserIds(),
                com.schippernaasttilde.collab.events.DocumentRole.valueOf(it.role().name())));
  }

  @Bean
  AvroMapping<ExportRequested> exportRequestedToAvro() {
    return new AvroMapping<>(
        ExportRequested.class,
        it ->
            new com.schippernaasttilde.collab.events.ExportRequested(
                EventHeaders.of(it, it.workspaceId(), it.requestedBy()),
                it.exportId(),
                it.documentId(),
                it.snapshotVersion(),
                switch (it.format()) {
                  case PNG -> com.schippernaasttilde.collab.events.ExportFormat.png;
                  case PDF -> com.schippernaasttilde.collab.events.ExportFormat.pdf;
                },
                it.pageId(),
                it.scale(),
                it.requestedBy()));
  }

  @Bean
  AvroMapping<CommentCreated> commentCreatedToAvro() {
    return new AvroMapping<>(
        CommentCreated.class,
        it ->
            new com.schippernaasttilde.collab.events.CommentCreated(
                EventHeaders.of(it, it.workspaceId(), it.authorId()),
                it.documentId(),
                it.title(),
                it.threadId(),
                it.commentId(),
                it.authorId(),
                it.text(),
                it.mentionedUserIds(),
                it.notifyUserIds()));
  }
}
