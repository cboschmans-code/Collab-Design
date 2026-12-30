package com.schippernaasttilde.collab.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutMessageUseCase.NotifyAboutMessage;
import com.schippernaasttilde.collab.worker.application.port.in.push.DeliverPushUseCase.DeliverPush;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory.Person;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.WorkspaceMembers;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ChannelNames;
import com.schippernaasttilde.collab.worker.application.port.out.notify.LiveNotifier;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRequestPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.notify.PresenceLookup;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ProcessedEvents;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushGateway;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushGateway.Result;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecord;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushThrottle;
import com.schippernaasttilde.collab.worker.application.service.notify.NotificationDelivery;
import com.schippernaasttilde.collab.worker.application.service.notify.NotifyAboutMessageHandler;
import com.schippernaasttilde.collab.worker.application.service.push.DeliverPushHandler;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidPushSubscription;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidQuietHours;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationKind;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushServices;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;
import com.schippernaasttilde.collab.worker.domain.model.notify.QuietHours;
import com.schippernaasttilde.collab.worker.domain.model.search.SearchText;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationRepository;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationSettingsRepository;
import com.schippernaasttilde.collab.worker.domain.repository.PushSubscriptionRepository;
import com.schippernaasttilde.collab.worker.domain.service.MentionText;
import com.schippernaasttilde.collab.worker.domain.service.notify.NotificationKindPolicy;
import com.schippernaasttilde.collab.worker.domain.service.notify.PushPolicy;
import com.schippernaasttilde.collab.worker.domain.service.search.SearchTextBuilder;
import com.schippernaasttilde.collab.worker.domain.service.search.SnippetSanitizer;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NotificationRulesTests {

  private static final Instant NOW = Instant.parse("2026-12-26T21:30:00Z");
  private static final PushServices SERVICES =
      new PushServices(List.of("fcm.googleapis.com", "*.push.apple.com"));

  private final UUID ada = UUID.randomUUID();
  private final UUID grace = UUID.randomUUID();
  private final UUID linus = UUID.randomUUID();
  private final UUID workspace = UUID.randomUUID();
  private final UUID channel = UUID.randomUUID();

  private final WorkerMetrics jobs = mock();
  private final UserDirectory users = mock();
  private final ProcessedEvents processed = mock();
  private final NotificationRepository notifications = mock();
  private final WorkspaceMembers workspaces = mock();
  private final ChannelNames channels = mock();
  private final PresenceLookup presence = mock();
  private final LiveNotifier live = mock();
  private final NotificationRequestPublisher requests = mock();
  private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  private final NotifyAboutMessageHandler notifier =
      new NotifyAboutMessageHandler(
          workspaces,
          channels,
          users,
          new NotificationDelivery(processed, notifications, presence, live, requests, jobs, clock),
          UUID::randomUUID);

  private final PushSubscriptionRepository subscriptions = mock();
  private final NotificationSettingsRepository settings = mock();
  private final PushThrottle throttle = mock();
  private final PushGateway gateway = mock();
  private final PushMetrics results = mock();
  private final DeliverPushHandler pushes =
      new DeliverPushHandler(
          subscriptions, settings, users, throttle, gateway, results, jobs, clock);

  private final PushSubscription phone = browser("phone");
  private final PushSubscription laptop = browser("laptop");
  private final DeliverPush push =
      new DeliverPush(UUID.randomUUID(), grace, channel, false, "t", "", "/l", NOW);

  @BeforeEach
  void prepare() {
    doAnswer(
            it -> {
              it.<Runnable>getArgument(1).run();
              return null;
            })
        .when(jobs)
        .run(any(), any());
    when(users.names(any())).thenReturn(Map.of(ada, "Ada", grace, "Grace"));
    when(users.find(any())).thenReturn(Map.of(grace, new Person("Grace", "Europe/Brussels")));
    when(workspaces.slugOf(workspace)).thenReturn(Optional.of("acme"));
    when(channels.find(channel)).thenReturn(Optional.of(new ChannelNames.Channel("design", false)));
    when(notifications.saveAll(any())).thenAnswer(it -> it.getArgument(0));
    when(presence.away(any())).thenReturn(Set.of(grace));
    when(subscriptions.findAll(grace)).thenReturn(List.of(phone, laptop));
    when(settings.find(any())).thenReturn(Optional.empty());
    when(throttle.claim(any(), any(), any())).thenReturn(true);
    when(gateway.send(any(), any())).thenReturn(Result.DELIVERED);
  }

  /** Anyone can call the constructor of a record. */
  @Test
  void constructorsRefuseWhatValidationRefuses() {
    var noon = LocalTime.NOON;
    assertThatIllegalArgumentException().isThrownBy(() -> new QuietHours(noon, noon));
    assertThatIllegalArgumentException().isThrownBy(() -> new SearchText(""));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new PushSubscription(grace, grace, "https://push", "short", "short"));
  }

  private PushSubscription browser(String name) {
    return new PushSubscription(UUID.randomUUID(), grace, name, "A".repeat(87), "A".repeat(22));
  }

  private static PushSubscriptionRecord to(PushSubscription browser) {
    return argThat(it -> it != null && it.id().equals(browser.id()));
  }

  @Test
  void prefersDmOverMentionOverReply() {
    assertThat(NotificationKindPolicy.kind(true, true, true)).isEqualTo(NotificationKind.DM);
    assertThat(NotificationKindPolicy.kind(false, true, true)).isEqualTo(NotificationKind.MENTION);
    assertThat(NotificationKindPolicy.kind(false, false, true))
        .isEqualTo(NotificationKind.THREAD_REPLY);
    assertThat(NotificationKindPolicy.kind(false, false, false))
        .as("@channel")
        .isEqualTo(NotificationKind.MENTION);
  }

  @Test
  void shortensTheTextOfANotification() {
    assertThat(NotificationKindPolicy.body(" two\n lines ")).isEqualTo("two lines");
    assertThat(NotificationKindPolicy.body("")).isEqualTo("Sent a file");
    assertThat(NotificationKindPolicy.body("x".repeat(200))).hasSize(200).endsWith("x");
    assertThat(NotificationKindPolicy.body("x".repeat(201))).hasSize(200).endsWith("x…");
    assertThat(NotificationKindPolicy.body("x".repeat(198) + "😀😀")).endsWith("x…");
  }

  @Test
  void showsNamesForMentions() {
    var text = "<@" + grace + "> and <@" + linus + "> cost $1";
    assertThat(MentionText.mentioned(text)).containsExactlyInAnyOrder(grace, linus);
    assertThat(MentionText.withNames(text, Map.of(grace, "G$1\\")))
        .isEqualTo("@G$1\\ and @someone cost $1");
  }

  @Test
  void respectsQuietHoursInTheTimeZoneOfTheUser() {
    var night = settings("22:00", "07:00");
    // 21:30 UTC is 22:30 in Brussels and 16:30 in New York.
    assertThat(PushPolicy.mayPush(night, "Europe/Brussels", NOW)).isFalse();
    assertThat(PushPolicy.mayPush(night, "America/New_York", NOW)).isTrue();
    assertThat(PushPolicy.mayPush(night, "Not/AZone", NOW)).as("UTC").isTrue();
    assertThat(PushPolicy.mayPush(NotificationSettings.DEFAULT, "Europe/Brussels", NOW)).isTrue();
    assertThat(PushPolicy.mayPush(new NotificationSettings(false, Optional.empty()), "UTC", NOW))
        .isFalse();

    var hours = new QuietHours(LocalTime.of(22, 0), LocalTime.of(7, 0));
    assertThat(hours.contains(LocalTime.of(22, 0))).isTrue();
    assertThat(hours.contains(LocalTime.MIDNIGHT)).isTrue();
    assertThat(hours.contains(LocalTime.of(7, 0))).isFalse();
    var lunch = new QuietHours(LocalTime.of(12, 0), LocalTime.of(13, 0));
    assertThat(lunch.contains(LocalTime.of(12, 59))).isTrue();
    assertThat(lunch.contains(LocalTime.of(11, 59))).isFalse();
  }

  private static NotificationSettings settings(String from, String to) {
    return NotificationSettings.validateThenCreate(true, LocalTime.parse(from), LocalTime.parse(to))
        .get();
  }

  @Test
  void needsBothEndsOfTheQuietHours() {
    var ten = LocalTime.of(10, 0);
    assertThat(QuietHours.validateThenCreate(null, null).get()).isEmpty();
    assertThat(QuietHours.validateThenCreate(ten, null).getError())
        .isEqualTo(new InvalidQuietHours());
    assertThat(QuietHours.validateThenCreate(null, ten).isInvalid()).isTrue();
    assertThat(QuietHours.validateThenCreate(ten, ten).isInvalid()).isTrue();
  }

  /** The worker calls these addresses, so nobody may point it at our own network. */
  @Test
  void onlyAcceptsKnownPushServices() {
    for (var it :
        List.of(
            "https://fcm.googleapis.com/fcm/send/x",
            "https://FCM.googleapis.com:443/x",
            "https://web.push.apple.com/x")) {
      assertThat(SERVICES.include(URI.create(it))).as(it).isTrue();
    }
    for (var it :
        List.of(
            "http://fcm.googleapis.com/x",
            "https://fcm.googleapis.com:8081/x",
            "https://fcm.googleapis.com@localhost/x",
            "https://x@fcm.googleapis.com/x",
            "https://fcm.googleapis.com.evil.com/x",
            "https://evilpush.apple.com/x",
            "https://push.apple.com/x",
            "https://collab-worker:8081/actuator",
            "file:///etc/passwd",
            "fcm.googleapis.com")) {
      assertThat(SERVICES.include(URI.create(it))).as(it).isFalse();
    }
  }

  @Test
  void checksTheKeysOfABrowser() {
    var key = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[65]);
    var secret = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]);
    var endpoint = "https://fcm.googleapis.com/x";
    assertThat(subscription(endpoint, key, secret)).isTrue();
    assertThat(subscription(endpoint, secret, secret)).isFalse();
    assertThat(subscription(endpoint, key, "%%%")).isFalse();
    assertThat(subscription(endpoint, null, secret)).isFalse();
    assertThat(subscription("not a url", key, secret)).isFalse();
    assertThat(subscription(null, key, secret)).isFalse();
    assertThat(
            PushSubscription.validateThenCreate(grace, grace, "x", key, secret, SERVICES)
                .getError())
        .isEqualTo(new InvalidPushSubscription());
  }

  private boolean subscription(String endpoint, String key, String secret) {
    return PushSubscription.validateThenCreate(grace, grace, endpoint, key, secret, SERVICES)
        .isValid();
  }

  @Test
  void keepsOnlyOurOwnMarks() {
    assertThat(SnippetSanitizer.sanitize("a <mark>b</mark> \uE000c\uE001 <i>d</i> & e"))
        .isEqualTo("a b <mark>c</mark> <i>d</i> & e");
    assertThat(SnippetSanitizer.sanitize("<ma<mark>rk>x")).doesNotContain("<mark>");
    var late = "x".repeat(300) + " \uE000hit\uE001 " + "y".repeat(300);
    assertThat(SnippetSanitizer.sanitize(late))
        .contains(" <mark>hit</mark> ")
        .hasSize(200 + "<mark></mark>".length());
    var long_ = "\uE000" + "z".repeat(300) + "\uE001";
    assertThat(SnippetSanitizer.sanitize(long_)).isEqualTo("<mark>" + "z".repeat(200) + "</mark>");
    assertThat(SnippetSanitizer.sanitize("no hits")).isEqualTo("no hits");
  }

  @Test
  void limitsWhatGoesIntoTheIndex() {
    assertThat(SearchTextBuilder.build("a\0b")).isEqualTo("ab");
    assertThat(
            SearchTextBuilder.build("é".repeat(100_000))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8))
        .hasSize(100 * 1024);
    var emoji = SearchTextBuilder.build("😀".repeat(50_000));
    assertThat(emoji.codePointCount(0, emoji.length())).isEqualTo(25 * 1024);
  }

  // The notifier

  private NotifyAboutMessage message(Set<UUID> audience) {
    return new NotifyAboutMessage(
        UUID.randomUUID(),
        NOW,
        workspace,
        UUID.randomUUID(),
        channel,
        null,
        ada,
        "secret plans for <@" + grace + ">",
        Set.of(grace),
        audience);
  }

  @Test
  void recordsAnEventOnlyWhenEverythingIsSent() {
    var message = message(Set.of(grace, linus));

    notifier.handle(message);

    var order = inOrder(notifications, live, requests, processed);
    order.verify(notifications).saveAll(argThat(it -> it.size() == 2));
    order.verify(live).notified(argThat(it -> it.getFirst().title().equals("Ada in #design")));
    order.verify(requests).publish(argThat(it -> it.size() == 1));
    order.verify(processed).add(any(), eq(message.eventId()), eq(NOW));

    doThrow(new DependencyUnavailable("Kafka", null)).when(requests).publish(any());
    var other = message(Set.of(grace));
    assertThatThrownBy(() -> notifier.handle(other)).isInstanceOf(DependencyUnavailable.class);
    verify(processed, never()).add(any(), eq(other.eventId()), any());
  }

  @Test
  void neverPutsTheTextInAPush() {
    notifier.handle(message(Set.of(grace)));

    verify(requests)
        .publish(
            argThat(it ->
                it.getFirst().title().equals("New message in #design")
                    && it.getFirst().notification().body().contains("secret")));
    assertThat(PushPolicy.title(NotificationKind.DM, null)).isEqualTo("New direct message");
    assertThat(PushPolicy.title(NotificationKind.DOC_SHARED, null)).doesNotContain("null");
    assertThat(PushPolicy.title(NotificationKind.MENTION, null))
        .isEqualTo("New comment in a canvas");
  }

  @Test
  void doesNothingTwiceOrForNobody() {
    when(processed.contains(any(), any())).thenReturn(true);
    notifier.handle(message(Set.of(grace)));
    notifier.handle(message(Set.of()));
    verifyNoInteractions(notifications, live, requests);
  }

  // The push sender

  @Test
  void triesOnlyTheBrowsersAgainThatDidNotAnswer() {
    when(gateway.send(to(laptop), any())).thenReturn(Result.UNAVAILABLE);

    assertThatThrownBy(() -> pushes.handle(push)).isInstanceOf(DependencyUnavailable.class);

    verify(throttle).delivered(push.notificationId(), phone.id());
    verify(throttle, never()).delivered(push.notificationId(), laptop.id());

    when(throttle.isDelivered(push.notificationId(), phone.id())).thenReturn(true);
    when(gateway.send(to(laptop), any())).thenReturn(Result.DELIVERED);
    pushes.handle(push);
    verify(gateway).send(to(phone), any());
  }

  @Test
  void forgetsABrowserThatIsGoneButNotOneThatRefuses() {
    when(gateway.send(to(phone), any())).thenReturn(Result.GONE);
    when(gateway.send(to(laptop), any())).thenReturn(Result.REFUSED);

    pushes.handle(push);

    verify(subscriptions).delete(grace, "phone");
    verify(subscriptions, never()).delete(grace, "laptop");
  }

  @Test
  void keepsQuietWhenItShould() {
    pushes.handle(
        new DeliverPush(
            UUID.randomUUID(), grace, channel, true, "t", "", "/", NOW.minus(Duration.ofHours(2))));
    when(settings.find(grace)).thenReturn(Optional.of(settings("22:00", "07:00")));
    pushes.handle(push);
    when(settings.find(grace)).thenReturn(Optional.empty());
    when(throttle.claim(any(), any(), any())).thenReturn(false);
    pushes.handle(push);

    verifyNoInteractions(gateway);
    verify(results).result("expired");
    verify(results).result("throttled");
    verify(notifications, never()).saveAll(anyList());
  }
}
