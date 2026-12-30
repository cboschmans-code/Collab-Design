package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutMessageUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutMessageUseCase.NotifyAboutMessage;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.WorkspaceMembers;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ChannelNames;
import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import com.schippernaasttilde.collab.worker.domain.service.MentionText;
import com.schippernaasttilde.collab.worker.domain.service.notify.NotificationKindPolicy;
import java.util.HashSet;

public class NotifyAboutMessageHandler implements NotifyAboutMessageUseCase {

  private final WorkspaceMembers workspaces;
  private final ChannelNames channels;
  private final UserDirectory users;
  private final NotificationDelivery delivery;
  private final IdGenerator ids;

  public NotifyAboutMessageHandler(
      WorkspaceMembers workspaces,
      ChannelNames channels,
      UserDirectory users,
      NotificationDelivery delivery,
      IdGenerator ids) {
    this.workspaces = workspaces;
    this.channels = channels;
    this.users = users;
    this.delivery = delivery;
    this.ids = ids;
  }

  @Override
  public void handle(NotifyAboutMessage command) {
    delivery.once(command.eventId(), command.audience(), () -> tell(command));
  }

  private void tell(NotifyAboutMessage it) {
    var slug = workspaces.slugOf(it.workspaceId());
    var channel = channels.find(it.channelId());
    if (slug.isEmpty() || channel.isEmpty()) {
      return; // deleted since
    }
    var people = new HashSet<>(MentionText.mentioned(it.text()));
    people.add(it.authorId());
    var names = users.names(people);
    var name = channel.get().name();
    var title =
        NotificationKindPolicy.title(
            names.getOrDefault(it.authorId(), NotificationDelivery.UNKNOWN), name);
    var body = NotificationKindPolicy.body(MentionText.withNames(it.text(), names));
    var link =
        NotificationKindPolicy.messageLink(
            slug.get(), it.channelId(), it.threadRootId(), it.messageId());
    delivery.tell(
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
}
