package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryGrants;
import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.canvas.domain.model.Grant;
import com.schippernaasttilde.collab.canvas.domain.model.GrantSubject;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public class QueryGrantsHandler implements QueryGrants {

  private final DocumentGate gate;
  private final Workspaces workspaces;
  private final ChannelMembership channels;

  public QueryGrantsHandler(DocumentGate gate, Workspaces workspaces, ChannelMembership channels) {
    this.gate = gate;
    this.workspaces = workspaces;
    this.channels = channels;
  }

  @Override
  public Either<CanvasFailure, List<GrantView>> grants(UUID userId, UUID documentId) {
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
}
