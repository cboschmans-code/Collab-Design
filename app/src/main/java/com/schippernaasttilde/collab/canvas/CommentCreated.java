package com.schippernaasttilde.collab.canvas;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

/**
 * Someone started a thread, or replied in one.
 *
 * @param text with mentions as &lt;@userId&gt;
 * @param mentionedUserIds who the text mentions, also when they cannot open the document
 * @param notifyUserIds who should hear about it. All of them can open the document
 */
@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record CommentCreated(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID documentId,
    String title,
    UUID threadId,
    UUID commentId,
    UUID authorId,
    String text,
    List<UUID> mentionedUserIds,
    List<UUID> notifyUserIds)
    implements IntegrationEvent {}
