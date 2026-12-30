package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.domain.service.MentionText;
import com.schippernaasttilde.collab.worker.domain.service.search.SearchTextBuilder;

/** What people can find of a message: with the names of who is mentioned, not their ids. */
public class IndexedText {

  private final UserDirectory users;

  public IndexedText(UserDirectory users) {
    this.users = users;
  }

  String of(String text) {
    return SearchTextBuilder.build(
        MentionText.withNames(text, users.names(MentionText.mentioned(text))));
  }
}
