package com.schippernaasttilde.collab.messaging.domain.service;

import com.schippernaasttilde.collab.messaging.domain.model.Mentions;
import com.schippernaasttilde.collab.messaging.domain.model.MessageText;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import java.util.LinkedHashSet;
import java.util.UUID;
import java.util.regex.Pattern;

/** Finds {@code <@userId>}, {@code @here} and {@code @channel} in a text. */
public final class MentionParser {

  private static final Pattern USER =
      Pattern.compile("<@([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})>");

  /** Not in an address such as me@here.com. */
  private static final Pattern EVERYONE =
      Pattern.compile("(?<![\\w.@-])@(?:here|channel)(?![\\w-])");

  private MentionParser() {}

  public static Mentions parse(MessageText text) {
    var users = new LinkedHashSet<UserId>();
    var matcher = USER.matcher(text.value());
    while (matcher.find()) {
      users.add(new UserId(UUID.fromString(matcher.group(1))));
    }
    return new Mentions(users, EVERYONE.matcher(text.value()).find());
  }
}
