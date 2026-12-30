package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutSharedDocumentUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutSharedDocumentUseCase.NotifyAboutSharedDocument;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.WorkspaceMembers;
import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationKind;
import com.schippernaasttilde.collab.worker.domain.service.notify.NotificationKindPolicy;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class NotifyAboutSharedDocumentHandler implements NotifyAboutSharedDocumentUseCase {

  private final WorkspaceMembers workspaces;
  private final UserDirectory users;
  private final NotificationDelivery delivery;
  private final IdGenerator ids;

  public NotifyAboutSharedDocumentHandler(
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
  public void handle(NotifyAboutSharedDocument command) {
    var audience = new HashSet<>(command.audience());
    audience.remove(command.sharedBy());
    delivery.once(command.eventId(), audience, () -> tell(command, audience));
  }

  private void tell(NotifyAboutSharedDocument it, Set<UUID> audience) {
    var slug = workspaces.slugOf(it.workspaceId());
    if (slug.isEmpty()) {
      return;
    }
    var sharedBy =
        users
            .names(Set.of(it.sharedBy()))
            .getOrDefault(it.sharedBy(), NotificationDelivery.UNKNOWN);
    delivery.tell(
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
}
