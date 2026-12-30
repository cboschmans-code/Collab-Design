package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutCommentUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutCommentUseCase.NotifyAboutComment;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.WorkspaceMembers;
import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import com.schippernaasttilde.collab.worker.domain.service.MentionText;
import com.schippernaasttilde.collab.worker.domain.service.notify.NotificationKindPolicy;
import java.util.HashSet;

public class NotifyAboutCommentHandler implements NotifyAboutCommentUseCase {

  private final WorkspaceMembers workspaces;
  private final UserDirectory users;
  private final NotificationDelivery delivery;
  private final IdGenerator ids;

  public NotifyAboutCommentHandler(
      WorkspaceMembers workspaces,
      UserDirectory users,
      NotificationDelivery delivery,
      IdGenerator ids) {
    this.workspaces = workspaces;
    this.users = users;
    this.delivery = delivery;
    this.ids = ids;
  }

  @Override
  public void handle(NotifyAboutComment command) {
    delivery.once(command.eventId(), command.audience(), () -> tell(command));
  }

  private void tell(NotifyAboutComment it) {
    var slug = workspaces.slugOf(it.workspaceId());
    if (slug.isEmpty()) {
      return;
    }
    var people = new HashSet<>(MentionText.mentioned(it.text()));
    people.add(it.authorId());
    var names = users.names(people);
    var title =
        NotificationKindPolicy.commentTitle(
            names.getOrDefault(it.authorId(), NotificationDelivery.UNKNOWN), it.title());
    var body = NotificationKindPolicy.body(MentionText.withNames(it.text(), names));
    var link = NotificationKindPolicy.commentLink(slug.get(), it.documentId(), it.threadId());
    delivery.tell(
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
}
