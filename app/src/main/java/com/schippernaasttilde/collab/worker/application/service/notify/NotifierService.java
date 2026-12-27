package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.worker.application.port.in.notify.Notify;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.WorkspaceMembers;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ChannelNames;
import com.schippernaasttilde.collab.worker.application.port.out.notify.LiveNotifier;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRequestPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.notify.PresenceLookup;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ProcessedEvents;
import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationKind;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationRepository;
import com.schippernaasttilde.collab.worker.domain.service.MentionText;
import com.schippernaasttilde.collab.worker.domain.service.notify.NotificationKindPolicy;
import com.schippernaasttilde.collab.worker.domain.service.notify.PushPolicy;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Saves the notifications, then tells the clients, and only then records the event as done. If we
 * stop halfway, all of it is repeated with the notifications that exist, and their ids tell the
 * push sender what it has sent.
 */
public class NotifierService implements Notify {

  private static final String GROUP = "collab-worker-notify";
  private static final String UNKNOWN = "Someone";

  private final ProcessedEvents processed;
  private final NotificationRepository notifications;
  private final WorkspaceMembers workspaces;
  private final ChannelNames channels;
  private final UserDirectory users;
  private final PresenceLookup presence;
  private final LiveNotifier live;
  private final NotificationRequestPublisher pushes;
  private final WorkerMetrics metrics;
  private final IdGenerator ids;
  private final Clock clock;

  public NotifierService(
      ProcessedEvents processed,
      NotificationRepository notifications,
      WorkspaceMembers workspaces,
      ChannelNames channels,
      UserDirectory users,
      PresenceLookup presence,
      LiveNotifier live,
      NotificationRequestPublisher pushes,
      WorkerMetrics metrics,
      IdGenerator ids,
      Clock clock) {
    this.processed = processed;
    this.notifications = notifications;
    this.workspaces = workspaces;
    this.channels = channels;
    this.users = users;
    this.presence = presence;
    this.live = live;
    this.pushes = pushes;
    this.metrics = metrics;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public void onMessageCreated(PostedMessage it) {
    once(it.eventId(), it.audience(), () -> aboutMessage(it));
  }

  private void aboutMessage(PostedMessage it) {
    var slug = workspaces.slugOf(it.workspaceId());
    var channel = channels.find(it.channelId());
    if (slug.isEmpty() || channel.isEmpty()) {
      return; // deleted since
    }
    var people = new HashSet<>(MentionText.mentioned(it.text()));
    people.add(it.authorId());
    var names = users.names(people);
    var name = channel.get().name();
    var title = NotificationKindPolicy.title(names.getOrDefault(it.authorId(), UNKNOWN), name);
    var body = NotificationKindPolicy.body(MentionText.withNames(it.text(), names));
    var link =
        NotificationKindPolicy.messageLink(
            slug.get(), it.channelId(), it.threadRootId(), it.messageId());
    tell(
        it.audience().stream()
            .map(user ->
                new Notification(
                    ids.next(),
                    it.workspaceId(),
                    user,
                    NotificationKindPolicy.kind(
                        channel.get().dm(),
                        it.mentioned().contains(user),
                        it.threadRootId() != null),
                    it.channelId(),
                    title,
                    body,
                    link,
                    it.eventId(),
                    it.at()))
            .toList(),
        name);
  }

  @Override
  public void onDocumentShared(SharedDocument it) {
    var audience = new HashSet<>(it.audience());
    audience.remove(it.sharedBy());
    once(it.eventId(), audience, () -> aboutDocument(it, audience));
  }

  private void aboutDocument(SharedDocument it, Set<UUID> audience) {
    var slug = workspaces.slugOf(it.workspaceId());
    if (slug.isEmpty()) {
      return;
    }
    var sharedBy = users.names(Set.of(it.sharedBy())).getOrDefault(it.sharedBy(), UNKNOWN);
    tell(
        audience.stream()
            .map(user ->
                new Notification(
                    ids.next(),
                    it.workspaceId(),
                    user,
                    NotificationKind.DOC_SHARED,
                    it.documentId(),
                    sharedBy + " shared a canvas with you",
                    NotificationKindPolicy.body(it.title()),
                    NotificationKindPolicy.documentLink(slug.get(), it.documentId()),
                    it.eventId(),
                    it.at()))
            .toList(),
        null);
  }

  @Override
  public void onCommentCreated(PostedComment it) {
    once(it.eventId(), it.audience(), () -> aboutComment(it));
  }

  private void aboutComment(PostedComment it) {
    var slug = workspaces.slugOf(it.workspaceId());
    if (slug.isEmpty()) {
      return;
    }
    var people = new HashSet<>(MentionText.mentioned(it.text()));
    people.add(it.authorId());
    var names = users.names(people);
    var title =
        NotificationKindPolicy.commentTitle(names.getOrDefault(it.authorId(), UNKNOWN), it.title());
    var body = NotificationKindPolicy.body(MentionText.withNames(it.text(), names));
    var link = NotificationKindPolicy.commentLink(slug.get(), it.documentId(), it.threadId());
    tell(
        it.audience().stream()
            .map(user ->
                new Notification(
                    ids.next(),
                    it.workspaceId(),
                    user,
                    NotificationKindPolicy.kind(false, it.mentioned().contains(user), true),
                    it.documentId(),
                    title,
                    body,
                    link,
                    it.eventId(),
                    it.at()))
            .toList(),
        null);
  }

  private void once(UUID eventId, Set<UUID> audience, Runnable work) {
    if (audience.isEmpty() || processed.contains(GROUP, eventId)) {
      return;
    }
    metrics.run("notify", work);
    processed.add(GROUP, eventId, clock.instant());
  }

  private void tell(List<Notification> made, String channel) {
    var saved = notifications.saveAll(made);
    live.notified(saved.stream().map(NotificationRecordMapper::toRecord).toList());
    var away = presence.away(saved.stream().map(Notification::userId).collect(Collectors.toSet()));
    pushes.publish(
        saved.stream()
            .filter(it -> away.contains(it.userId()))
            .map(it ->
                new NotificationRequestPublisher.PushRequest(
                    NotificationRecordMapper.toRecord(it), PushPolicy.title(it.kind(), channel)))
            .toList());
  }
}
