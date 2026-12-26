package com.schippernaasttilde.collab.worker.domain.service.notify;

import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationKind;
import java.util.UUID;

/** What a notification is about, and what it says. */
public final class NotificationKindPolicy {

  private static final int MAX_BODY = 200;
  private static final String ONLY_FILES = "Sent a file";

  private NotificationKindPolicy() {}

  /** DM beats mention beats thread reply. Who is left was reached by @here or @channel. */
  public static NotificationKind kind(boolean dm, boolean mentioned, boolean reply) {
    if (dm) {
      return NotificationKind.DM;
    }
    return mentioned || !reply ? NotificationKind.MENTION : NotificationKind.THREAD_REPLY;
  }

  /**
   * @param channel null for a DM
   */
  public static String title(String author, String channel) {
    return channel == null ? author : author + " in #" + channel;
  }

  /**
   * @param text with names for mentions
   */
  public static String body(String text) {
    var line = text.replace("\0", "").replaceAll("\\s+", " ").strip();
    if (line.isEmpty()) {
      return ONLY_FILES;
    }
    if (line.length() <= MAX_BODY) {
      return line;
    }
    int end = MAX_BODY - 1;
    return line.substring(0, Character.isHighSurrogate(line.charAt(end - 1)) ? end - 1 : end) + "…";
  }

  /**
   * @param threadRootId null when the message is not a reply
   */
  public static String messageLink(
      String workspaceSlug, UUID channelId, UUID threadRootId, UUID messageId) {
    return "/w/"
        + workspaceSlug
        + "/c/"
        + channelId
        + (threadRootId == null ? "?" : "?thread=" + threadRootId + "&")
        + "m="
        + messageId;
  }

  public static String commentTitle(String author, String documentTitle) {
    return author + " commented in " + documentTitle;
  }

  public static String commentLink(String workspaceSlug, UUID documentId, UUID threadId) {
    return documentLink(workspaceSlug, documentId) + "?comment=" + threadId;
  }

  public static String documentLink(String workspaceSlug, UUID documentId) {
    return "/w/" + workspaceSlug + "/canvas/" + documentId;
  }
}
