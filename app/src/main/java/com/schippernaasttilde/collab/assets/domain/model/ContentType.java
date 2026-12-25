package com.schippernaasttilde.collab.assets.domain.model;

import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidContentType;
import io.vavr.control.Validation;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jmolecules.ddd.annotation.ValueObject;

/** As the browser says. The worker checks it. Without parameters such as charset. */
@ValueObject
public record ContentType(String value) {

  private static final String PART = "[a-z0-9][a-z0-9!#$&^_.+-]{0,126}";
  private static final Pattern FORMAT = Pattern.compile(PART + "/" + PART);

  /** Uses the pattern, so it has to come after it. */
  public static final ContentType UNKNOWN = new ContentType("application/octet-stream");

  public ContentType {
    if (!FORMAT.matcher(value).matches()) {
      throw new IllegalArgumentException("Not a content type");
    }
  }

  public static Validation<InvalidInput, ContentType> validateThenCreate(String raw) {
    var value = raw == null ? "" : raw.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
    return FORMAT.matcher(value).matches()
        ? Validation.valid(new ContentType(value))
        : Validation.invalid(new InvalidContentType());
  }
}
