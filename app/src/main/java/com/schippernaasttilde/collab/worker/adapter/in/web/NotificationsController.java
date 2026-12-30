package com.schippernaasttilde.collab.worker.adapter.in.web;

import static com.schippernaasttilde.collab.worker.adapter.in.web.WorkerProblems.valid;

import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Cursors;
import com.schippernaasttilde.collab.shared.web.Problems;
import com.schippernaasttilde.collab.worker.application.port.in.notify.AddBrowserUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.AddBrowserUseCase.AddBrowser;
import com.schippernaasttilde.collab.worker.application.port.in.notify.ChangeNotificationSettingsUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.ChangeNotificationSettingsUseCase.ChangeNotificationSettings;
import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkAllNotificationsReadUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkAllNotificationsReadUseCase.MarkAllNotificationsRead;
import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkNotificationsReadUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkNotificationsReadUseCase.MarkNotificationsRead;
import com.schippernaasttilde.collab.worker.application.port.in.notify.QueryNotifications;
import com.schippernaasttilde.collab.worker.application.port.in.notify.RemoveBrowserUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.RemoveBrowserUseCase.RemoveBrowser;
import com.schippernaasttilde.collab.worker.application.view.NotificationPosition;
import com.schippernaasttilde.collab.worker.application.view.NotificationView;
import com.schippernaasttilde.collab.worker.config.PushProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class NotificationsController
    implements com.schippernaasttilde.contracts.worker.api.NotificationsApi {

  private static final int MAX_USER_AGENT = 500;

  private final MarkNotificationsReadUseCase markRead;
  private final MarkAllNotificationsReadUseCase markAllRead;
  private final ChangeNotificationSettingsUseCase changeSettings;
  private final AddBrowserUseCase addBrowser;
  private final RemoveBrowserUseCase removeBrowser;
  private final QueryNotifications notifications;
  private final String vapidPublicKey;
  private final HttpServletRequest request;

  /**
   * @param request stands for the current one
   */
  NotificationsController(
      MarkNotificationsReadUseCase markRead,
      MarkAllNotificationsReadUseCase markAllRead,
      ChangeNotificationSettingsUseCase changeSettings,
      AddBrowserUseCase addBrowser,
      RemoveBrowserUseCase removeBrowser,
      QueryNotifications notifications,
      PushProperties push,
      HttpServletRequest request) {
    this.markRead = markRead;
    this.markAllRead = markAllRead;
    this.changeSettings = changeSettings;
    this.addBrowser = addBrowser;
    this.removeBrowser = removeBrowser;
    this.notifications = notifications;
    this.vapidPublicKey = push.publicKey();
    this.request = request;
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.worker.model.NotificationPage>
      listNotifications(Boolean unread, String cursor, Integer limit) {
    var after =
        cursor == null
            ? null
            : Cursors.decode(
                cursor,
                2,
                it ->
                    new NotificationPosition(Instant.parse(it.get(0)), UUID.fromString(it.get(1))));
    var page = notifications.list(CurrentUser.get().id(), unread, after, limit);
    var next = page.next();
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.worker.model.NotificationPage(
                page.items().stream().map(NotificationsController::notification).toList(),
                page.unreadCount())
            .nextCursor(
                next == null
                    ? null
                    : Cursors.encode(next.createdAt().toString(), next.id().toString())));
  }

  private static com.schippernaasttilde.contracts.worker.model.Notification notification(
      NotificationView it) {
    return new com.schippernaasttilde.contracts.worker.model.Notification(
            it.id(),
            it.workspaceId(),
            com.schippernaasttilde.contracts.worker.model.NotificationKind.valueOf(it.kind()),
            it.title(),
            it.body(),
            it.link(),
            it.createdAt())
        .readAt(it.readAt());
  }

  @Override
  public ResponseEntity<Void> markNotificationsRead(
      com.schippernaasttilde.contracts.worker.model.ReadNotifications body) {
    var ids = body.getIds() == null ? List.<UUID>of() : body.getIds();
    var all = Boolean.TRUE.equals(body.getAll());
    if (all != ids.isEmpty()) {
      throw new ErrorResponseException(
          HttpStatus.BAD_REQUEST, Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST"), null);
    }
    if (all) {
      markAllRead.handle(new MarkAllNotificationsRead(CurrentUser.get().id()));
    } else {
      markRead.handle(
          valid(MarkNotificationsRead.validateThenCreate(CurrentUser.get().id(), ids))
              .getOrElseThrow(WorkerProblems::exception));
    }
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.worker.model.NotificationSettings>
      getNotificationSettings() {
    var it = notifications.settings(CurrentUser.get().id());
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.worker.model.NotificationSettings(it.pushEnabled())
            .quietFrom(it.quietFrom() == null ? null : it.quietFrom().toString())
            .quietTo(it.quietTo() == null ? null : it.quietTo().toString()));
  }

  @Override
  public ResponseEntity<Void> updateNotificationSettings(
      com.schippernaasttilde.contracts.worker.model.NotificationSettings body) {
    changeSettings
        .handle(
            new ChangeNotificationSettings(
                CurrentUser.get().id(),
                body.getPushEnabled(),
                time(body.getQuietFrom()),
                time(body.getQuietTo())))
        .getOrElseThrow(WorkerProblems::exception);
    return ResponseEntity.noContent().build();
  }

  private static LocalTime time(String value) {
    return value == null ? null : LocalTime.parse(value);
  }

  @Override
  public ResponseEntity<Void> addPushSubscription(
      com.schippernaasttilde.contracts.worker.model.PushSubscription body) {
    var userAgent = request.getHeader("User-Agent");
    valid(
            AddBrowser.validateThenCreate(
                CurrentUser.get().id(),
                body.getEndpoint(),
                body.getKeys().getP256dh(),
                body.getKeys().getAuth(),
                userAgent == null
                    ? null
                    : userAgent.substring(0, Math.min(userAgent.length(), MAX_USER_AGENT))))
        .flatMap(addBrowser::handle)
        .getOrElseThrow(WorkerProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> removePushSubscription(String endpoint) {
    removeBrowser.handle(
        valid(RemoveBrowser.validateThenCreate(CurrentUser.get().id(), endpoint))
            .getOrElseThrow(WorkerProblems::exception));
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.worker.model.VapidPublicKey>
      getVapidPublicKey() {
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.worker.model.VapidPublicKey(vapidPublicKey));
  }
}
