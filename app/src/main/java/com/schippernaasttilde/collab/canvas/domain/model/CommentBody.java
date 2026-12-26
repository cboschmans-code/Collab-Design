package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.InvalidComment;
import io.vavr.control.Validation;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record CommentBody(String value) {

  private static final int MAX_LENGTH = 5_000;

  /** The same notation as in chat. */
  private static final Pattern MENTION =
      Pattern.compile("<@([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})>");

  public CommentBody {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a comment");
    }
  }

  public static Validation<InvalidInput, CommentBody> validateThenCreate(String raw) {
    var body = raw == null ? "" : raw.strip();
    return isValid(body)
        ? Validation.valid(new CommentBody(body))
        : Validation.invalid(new InvalidComment());
  }

  private static boolean isValid(String body) {
    var length = body.codePointCount(0, body.length());
    return length >= 1 && length <= MAX_LENGTH && StorableText.isStorable(body);
  }

  public Set<UserId> mentioned() {
    return MENTION
        .matcher(value)
        .results()
        .map(it -> new UserId(UUID.fromString(it.group(1))))
        .collect(Collectors.toSet());
  }

  /** Comments do not belong in logs. */
  @Override
  public String toString() {
    return "CommentBody[" + value.length() + " characters]";
  }
}
