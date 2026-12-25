package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.UserSummary;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Reads columns that several queries share. */
final class Rows {

  static final String USER_COLUMNS =
      "u.id, u.display_name, u.email, u.avatar_asset_id, u.timezone, u.status";

  private Rows() {}

  static UserSummary user(ResultSet row, int number) throws SQLException {
    return new UserSummary(
        row.getObject("id", UUID.class),
        row.getString("display_name"),
        row.getString("email"),
        row.getObject("avatar_asset_id", UUID.class),
        row.getString("timezone"),
        "ACTIVE".equals(row.getString("status")));
  }

  static Instant instant(ResultSet row, String column) throws SQLException {
    return row.getObject(column, OffsetDateTime.class).toInstant();
  }

  static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
