package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ShareDocuments;
import com.schippernaasttilde.collab.canvas.application.port.out.AccessCache;
import com.schippernaasttilde.collab.canvas.application.port.out.AuditTrail;
import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.SubjectNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidGrants;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.Grant;
import com.schippernaasttilde.collab.canvas.domain.model.GrantRole;
import com.schippernaasttilde.collab.canvas.domain.model.GrantSubject;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;

public class SharingService implements ShareDocuments {

  private final DocumentRepository documents;
  private final DocumentQueries queries;
  private final DocumentGate gate;
  private final Workspaces workspaces;
  private final ChannelMembership channels;
  private final DocumentAnnouncer announcer;
  private final SyncNotifier sync;
  private final AccessCache cache;
  private final AuditTrail audit;
  private final CanvasPolicy policy;
  private final Clock clock;

  public SharingService(
      DocumentRepository documents,
      DocumentQueries queries,
      DocumentGate gate,
      Workspaces workspaces,
      ChannelMembership channels,
      DocumentAnnouncer announcer,
      SyncNotifier sync,
      AccessCache cache,
      AuditTrail audit,
      CanvasPolicy policy,
      Clock clock) {
    this.documents = documents;
    this.queries = queries;
    this.gate = gate;
    this.workspaces = workspaces;
    this.channels = channels;
    this.announcer = announcer;
    this.sync = sync;
    this.cache = cache;
    this.audit = audit;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public Either<CanvasFailure, List<GrantView>> listGrants(UUID userId, UUID documentId) {
    return gate.viewable(userId, documentId)
        .map(access -> {
          var grants = access.document().grants();
          var names =
              workspaces.namesOf(
                  grants.stream()
                      .map(Grant::subject)
                      .filter(GrantSubject::isUser)
                      .map(GrantSubject::id)
                      .toList());
          return grants.stream()
              .map(it ->
                  new GrantView(
                      GrantView.SubjectType.valueOf(it.subject().type().name()),
                      it.subject().id(),
                      switch (it.subject().type()) {
                        case USER -> names.get(it.subject().id());
                        case CHANNEL ->
                            channels.nameFor(access.user().value(), it.subject().id()).orElse(null);
                        case WORKSPACE -> null;
                      },
                      GrantView.Role.valueOf(it.role().name()),
                      it.grantedAt()))
              .toList();
        })
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> replaceGrants(
      UUID userId, UUID documentId, List<NewGrant> grants) {
    return gate.lockForSharing(userId, documentId)
        .<Void>flatMap(access -> {
          var document = access.document();
          var before = roles(document);
          return wanted(grants, document.workspaceId())
              .flatMap(it ->
                  document
                      .replaceGrants(it, policy.maxGrants(), access.user(), clock.instant())
                      .flatMap(ok -> requireSubjects(access, before.keySet(), it.keySet())))
              .map(ok -> {
                var after = roles(document);
                if (!after.equals(before)) {
                  documents.save(document);
                  tell(access, before, after);
                }
                return null;
              });
        })
        .mapLeft(CanvasFailures::of);
  }

  private static Map<GrantSubject, GrantRole> roles(CanvasDocument document) {
    return document.grants().stream().collect(Collectors.toMap(Grant::subject, Grant::role));
  }

  private static Either<CanvasError, Map<GrantSubject, GrantRole>> wanted(
      List<NewGrant> grants, WorkspaceId workspace) {
    var wanted = new LinkedHashMap<GrantSubject, GrantRole>();
    for (var it : grants) {
      var type = GrantSubject.Type.valueOf(it.type().name());
      var id = type == GrantSubject.Type.WORKSPACE ? workspace.value() : it.subjectId();
      var role = GrantRole.valueOf(it.role().name());
      if (id == null || wanted.put(new GrantSubject(type, id), role) != null) {
        return Either.left(new InvalidRequest(List.of(new InvalidGrants())));
      }
    }
    return Either.right(wanted);
  }

  /** Only of new ones: someone may have left, and that should not block other changes. */
  private Either<CanvasError, Void> requireSubjects(
      DocumentGate.Access access, Set<GrantSubject> before, Set<GrantSubject> after) {
    var workspace = access.document().workspaceId();
    var added = after.stream().filter(it -> !before.contains(it)).toList();
    var members = workspaces.rolesOf(users(added), workspace).keySet();
    return added.stream()
        .filter(it ->
            switch (it.type()) {
              case USER -> !members.contains(new UserId(it.id()));
              case CHANNEL ->
                  !channels.canShareWith(access.user().value(), it.id(), workspace.value());
              case WORKSPACE -> false;
            })
        .findFirst()
        .<Either<CanvasError, Void>>map(it -> Either.left(new SubjectNotFound(it.id())))
        .orElseGet(() -> Either.right(null));
  }

  private static List<UserId> users(Collection<GrantSubject> subjects) {
    return subjects.stream().filter(GrantSubject::isUser).map(it -> new UserId(it.id())).toList();
  }

  private void tell(
      DocumentGate.Access access,
      Map<GrantSubject, GrantRole> before,
      Map<GrantSubject, GrantRole> after) {
    var document = access.document();
    var changed = new LinkedHashSet<>(before.keySet());
    changed.addAll(after.keySet());
    changed.removeIf(it -> before.get(it) == after.get(it));
    gained(access, before, after)
        .forEach((role, users) -> announcer.shared(document, access.user(), users, role));
    audit.record(
        document.workspaceId().value(),
        access.user().value(),
        "DOCUMENT_SHARING_CHANGED",
        Map.of(
            "documentId",
            document.id().value().toString(),
            "changes",
            changed.stream()
                .map(
                    it -> it.type() + " " + it.id() + ": " + before.get(it) + " > " + after.get(it))
                .collect(Collectors.joining(", "))));
    var people = Set.copyOf(users(changed));
    people.forEach(it -> cache.evict(it.value(), document.workspaceId().value()));
    if (people.size() == changed.size()) {
      sync.accessChanged(
          document.id().value(), people.stream().map(UserId::value).collect(Collectors.toSet()));
    } else {
      sync.accessChangedForEveryone(document.id().value());
    }
  }

  /**
   * Who can open the document from now on, in person or through a channel. Sharing it with the
   * whole workspace tells nobody.
   */
  private Map<GrantRole, List<UserId>> gained(
      DocumentGate.Access access,
      Map<GrantSubject, GrantRole> before,
      Map<GrantSubject, GrantRole> after) {
    var document = access.document();
    var old = people(before);
    var now = people(after);
    now.keySet().removeAll(old.keySet());
    now.remove(document.owner());
    now.remove(access.user());
    var roles = workspaces.rolesOf(now.keySet(), document.workspaceId());
    var everyoneCould =
        before.keySet().stream().anyMatch(it -> it.type() == GrantSubject.Type.WORKSPACE);
    return now.entrySet().stream()
        .filter(it -> {
          var role = roles.get(it.getKey());
          var guest = role == WorkspaceRole.GUEST;
          var inPerson = after.containsKey(GrantSubject.user(it.getKey()));
          return role != null && (guest ? inPerson : !everyoneCould);
        })
        .collect(
            Collectors.groupingBy(
                Map.Entry::getValue, Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
  }

  /** The people behind the grants, with the best role that each of them gets. */
  private Map<UserId, GrantRole> people(Map<GrantSubject, GrantRole> grants) {
    var people = new HashMap<UserId, GrantRole>();
    grants.forEach((subject, role) -> {
      var found =
          switch (subject.type()) {
            case USER -> Set.of(new UserId(subject.id()));
            case CHANNEL ->
                channels.membersOf(subject.id()).stream()
                    .map(UserId::new)
                    .collect(Collectors.toSet());
            case WORKSPACE -> Set.<UserId>of();
          };
      found.forEach(
          it -> people.merge(it, role, (one, other) -> one == GrantRole.EDITOR ? one : other));
    });
    return people;
  }

  /** Canvas sync hears from the auth module that someone left. */
  @Override
  @Transactional
  public void forgetMember(UUID userId, UUID workspaceId, Instant leftAt) {
    for (var id : queries.sharedWith(userId, workspaceId)) {
      documents
          .findAndLock(new DocumentId(id))
          .filter(it -> it.forget(new UserId(userId), leftAt))
          .ifPresent(documents::save);
    }
    cache.evict(userId, workspaceId);
  }
}
