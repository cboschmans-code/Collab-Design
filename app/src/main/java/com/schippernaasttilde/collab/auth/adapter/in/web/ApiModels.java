package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.shared.web.Cursors;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** From our views to the generated API models, which have some of the same names. */
final class ApiModels {

  private ApiModels() {}

  static com.schippernaasttilde.contracts.auth.model.User user(UserSummary it) {
    return new com.schippernaasttilde.contracts.auth.model.User(
            it.id(), it.displayName(), it.email(), it.timezone(), it.active())
        .avatarAssetId(it.avatarAssetId());
  }

  static com.schippernaasttilde.contracts.auth.model.SignedInUser signedInUser(UserSummary it) {
    return new com.schippernaasttilde.contracts.auth.model.SignedInUser(
            it.id(), it.displayName(), it.email(), it.timezone())
        .avatarAssetId(it.avatarAssetId());
  }

  static com.schippernaasttilde.contracts.auth.model.Workspace workspace(WorkspaceView it) {
    return new com.schippernaasttilde.contracts.auth.model.Workspace(
        it.id(), it.name(), it.slug(), role(it.role()), it.legalHold());
  }

  static com.schippernaasttilde.contracts.auth.model.WorkspaceRole role(WorkspaceRole role) {
    return com.schippernaasttilde.contracts.auth.model.WorkspaceRole.valueOf(role.name());
  }

  static WorkspaceRole role(com.schippernaasttilde.contracts.auth.model.WorkspaceRole role) {
    return WorkspaceRole.valueOf(role.name());
  }

  /** One row more than the page was asked for, to know whether there is a next page. */
  static <T, R> List<R> page(List<T> rows, int limit, Function<T, R> toModel) {
    return rows.stream().limit(limit).map(toModel).toList();
  }

  static <T> String nextCursor(List<T> rows, int limit, Function<T, UUID> id) {
    return rows.size() > limit ? Cursors.encode(id.apply(rows.get(limit - 1)).toString()) : null;
  }

  static UUID cursor(String cursor) {
    return cursor == null
        ? null
        : Cursors.decode(cursor, 1, values -> UUID.fromString(values.getFirst()));
  }
}
