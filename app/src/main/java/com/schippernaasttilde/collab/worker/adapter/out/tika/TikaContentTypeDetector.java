package com.schippernaasttilde.collab.worker.adapter.out.tika;

import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ContentTypeDetector;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.DetectedType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.mime.MediaType;
import org.apache.tika.mime.MediaTypeRegistry;
import org.apache.tika.mime.MimeTypes;
import org.apache.tika.parser.ParseContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Looks at the first bytes only. */
@Component
@Profile("worker")
class TikaContentTypeDetector implements ContentTypeDetector {

  /** Many formats look like these. */
  private static final Set<MediaType> VAGUE =
      Set.of(MediaType.OCTET_STREAM, MediaType.TEXT_PLAIN, MediaType.APPLICATION_ZIP);

  private final MimeTypes types = MimeTypes.getDefaultMimeTypes();
  private final MediaTypeRegistry registry = types.getMediaTypeRegistry();

  @Override
  public DetectedType detect(Path file, String declaredType) {
    var found = registry.normalize(read(file));
    return new DetectedType(found.toString(), conclusive(found, declaredType));
  }

  private MediaType read(Path file) {
    try (var in = TikaInputStream.get(file)) {
      return types.detect(in, new Metadata(), new ParseContext()).getBaseType();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Optional<String> conclusive(MediaType found, String declaredType) {
    var declared = MediaType.parse(declaredType);
    if (VAGUE.contains(found) || found.getSubtype().startsWith("x-tika-")) {
      return Optional.empty();
    }
    if (declared != null) {
      var base = registry.normalize(declared.getBaseType());
      if (base.equals(found)) {
        return Optional.of(declaredType); // another name for the same type
      }
      if (registry.isSpecializationOf(base, found)) {
        return Optional.empty(); // such as SVG, which is XML
      }
    }
    return Optional.of(found.toString());
  }
}
